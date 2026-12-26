/* TávAsztal – JNI-híd a libvncclient fölött.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Szálkezelés:
 *  - nativeConnect és nativePoll ugyanazon a (Kotlin által indított) hálózati szálon fut;
 *  - a több részből álló üzenetek (vágólap, átméretezés) szintén ezen a szálon mennek ki;
 *  - egér- és billentyűesemény másik szálról is küldhető: ezek egyetlen írásból állnak,
 *    a wlock (sima socket) illetve a tlsRwMutex (TLS) tartja őket egyben;
 *  - a képpuffert az fblock védi az újrafoglalás ellen.
 */
#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <errno.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>

#include <openssl/provider.h>
#include <openssl/ssl.h>
#include <rfb/rfbclient.h>

#define TAG "tavasztal-vnc"
#define JNI(ret, name) JNIEXPORT ret JNICALL Java_hu_tavasztal_vnc_VncNative_##name

static JavaVM* g_vm;
static jmethodID m_size, m_update, m_cursor, m_clip, m_bell, m_cert, m_cred, m_screens;
static int g_tag; /* a címe az rfbClientSetClientData kulcsa */

typedef struct
{
	rfbClient* c;
	jobject cb;
	pthread_mutex_t wlock;  /* rekurzív: küldés */
	pthread_mutex_t fblock; /* képpuffer */
	pthread_mutex_t loglock;
	size_t fbcap;
	int bpp;
	int dx1, dy1, dx2, dy2; /* az aktuális frissítés befoglaló téglalapja */
	uint8_t fingerprint[32];
	bool has_fp;
	bool cert_rejected;
	bool cred_cancelled;
	atomic_bool stop;
	int screens[16 * 4];
	char log[512];
	rfbSocketOps ops;
} vnc_t;

static JNIEnv* env_get(void)
{
	JNIEnv* env = NULL;
	(*g_vm)->GetEnv(g_vm, (void**)&env, JNI_VERSION_1_6);
	return env; /* minden visszahívás Kotlin-szálon fut, ezért csatolva van */
}

static vnc_t* self(rfbClient* c)
{
	return (vnc_t*)rfbClientGetClientData(c, &g_tag);
}

/* Java-kivétel esetén naplózunk és továbbmegyünk: natív kódban nem maradhat függőben. */
static bool clear_exc(JNIEnv* env)
{
	if (!(*env)->ExceptionCheck(env))
		return false;
	(*env)->ExceptionDescribe(env);
	(*env)->ExceptionClear(env);
	return true;
}

/* ---- napló: az utolsó sort megőrizzük a hibaüzenethez ---- */
static void log_line(rfbClient* c, int prio, const char* fmt, va_list ap)
{
	char line[512];
	vsnprintf(line, sizeof(line), fmt, ap);
	size_t n = strlen(line);
	while (n && (line[n - 1] == '\n' || line[n - 1] == '\r'))
		line[--n] = 0;
	if (!n)
		return;
	vnc_t* v = c ? self(c) : NULL;
	if (v)
	{
		pthread_mutex_lock(&v->loglock);
		memcpy(v->log, line, n + 1);
		pthread_mutex_unlock(&v->loglock);
	}
	__android_log_write(prio, TAG, line);
}
static void log_info(rfbClient* c, const char* fmt, va_list ap) { log_line(c, ANDROID_LOG_DEBUG, fmt, ap); }
static void log_err(rfbClient* c, const char* fmt, va_list ap) { log_line(c, ANDROID_LOG_WARN, fmt, ap); }

/* ---- socketműveletek ---- */
static rfbBool op_send(rfbClient* c, const char* buf, unsigned int n)
{
	vnc_t* v = self(c);
	pthread_mutex_lock(&v->wlock);
	rfbBool r = rfbDefaultSocketWrite(c, buf, n);
	pthread_mutex_unlock(&v->wlock);
	return r;
}

static void tune_socket(rfbClient* c)
{
	int one = 1, idle = 20, intvl = 5, cnt = 4;
	setsockopt(c->sock, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
	setsockopt(c->sock, SOL_SOCKET, SO_KEEPALIVE, &one, sizeof(one));
	setsockopt(c->sock, IPPROTO_TCP, TCP_KEEPIDLE, &idle, sizeof(idle));
	setsockopt(c->sock, IPPROTO_TCP, TCP_KEEPINTVL, &intvl, sizeof(intvl));
	setsockopt(c->sock, IPPROTO_TCP, TCP_KEEPCNT, &cnt, sizeof(cnt));
}

/* ---- libvncclient visszahívások ---- */
static rfbBool cb_malloc(rfbClient* c)
{
	vnc_t* v = self(c);
	if (c->width <= 0 || c->height <= 0 || c->width > 16384 || c->height > 16384)
		return FALSE;
	const size_t need = (size_t)c->width * (size_t)c->height * (size_t)(v->bpp / 8);
	pthread_mutex_lock(&v->fblock);
	uint8_t* p = calloc(1, need);
	if (p)
	{
		free(c->frameBuffer);
		c->frameBuffer = p;
		v->fbcap = need;
	}
	pthread_mutex_unlock(&v->fblock);
	if (!p)
		return FALSE;
	v->dx1 = v->dy1 = INT32_MAX;
	v->dx2 = v->dy2 = 0;
	JNIEnv* env = env_get();
	(*env)->CallVoidMethod(env, v->cb, m_size, c->width, c->height);
	return clear_exc(env) ? FALSE : TRUE;
}

static void cb_rect(rfbClient* c, int x, int y, int w, int h)
{
	vnc_t* v = self(c);
	if (x < v->dx1) v->dx1 = x;
	if (y < v->dy1) v->dy1 = y;
	if (x + w > v->dx2) v->dx2 = x + w;
	if (y + h > v->dy2) v->dy2 = y + h;
}

static void cb_finished(rfbClient* c)
{
	vnc_t* v = self(c);
	if (v->dx2 <= v->dx1 || v->dy2 <= v->dy1)
		return;
	JNIEnv* env = env_get();
	(*env)->CallVoidMethod(env, v->cb, m_update, v->dx1, v->dy1, v->dx2 - v->dx1, v->dy2 - v->dy1);
	clear_exc(env);
	v->dx1 = v->dy1 = INT32_MAX;
	v->dx2 = v->dy2 = 0;
}

static void cb_cursor(rfbClient* c, int hx, int hy, int w, int h, int bytes)
{
	vnc_t* v = self(c);
	JNIEnv* env = env_get();
	if (w <= 0 || h <= 0 || w > 512 || h > 512 || !c->rcSource || !c->rcMask)
	{
		(*env)->CallVoidMethod(env, v->cb, m_cursor, (jobject)NULL, 0, 0, 0, 0);
		clear_exc(env);
		return;
	}
	const int n = w * h;
	jint* px = malloc((size_t)n * sizeof(jint));
	if (!px)
		return;
	const rfbPixelFormat* f = &c->format;
	for (int i = 0; i < n; i++)
	{
		uint32_t p = 0;
		if (bytes == 4)
			memcpy(&p, c->rcSource + (size_t)i * 4, 4);
		else if (bytes == 2)
		{
			uint16_t q;
			memcpy(&q, c->rcSource + (size_t)i * 2, 2);
			p = q;
		}
		else
			p = c->rcSource[i];
		const uint32_t r = ((p >> f->redShift) & f->redMax) * 255u / f->redMax;
		const uint32_t g = ((p >> f->greenShift) & f->greenMax) * 255u / f->greenMax;
		const uint32_t b = ((p >> f->blueShift) & f->blueMax) * 255u / f->blueMax;
		px[i] = c->rcMask[i] ? (jint)(0xFF000000u | (r << 16) | (g << 8) | b) : 0;
	}
	jintArray arr = (*env)->NewIntArray(env, n);
	if (arr)
	{
		(*env)->SetIntArrayRegion(env, arr, 0, n, px);
		(*env)->CallVoidMethod(env, v->cb, m_cursor, arr, w, h, hx, hy);
		(*env)->DeleteLocalRef(env, arr);
	}
	clear_exc(env);
	free(px);
}

static void clip_bytes(rfbClient* c, const char* s, int len, bool utf8)
{
	vnc_t* v = self(c);
	if (!s || len < 0)
		return;
	JNIEnv* env = env_get();
	jbyteArray arr = (*env)->NewByteArray(env, len);
	if (arr)
	{
		(*env)->SetByteArrayRegion(env, arr, 0, len, (const jbyte*)s);
		(*env)->CallVoidMethod(env, v->cb, m_clip, arr, (jboolean)utf8);
		(*env)->DeleteLocalRef(env, arr);
	}
	clear_exc(env);
}
static void cb_cut(rfbClient* c, const char* s, int len) { clip_bytes(c, s, len, false); }
static void cb_cut8(rfbClient* c, const char* s, int len) { clip_bytes(c, s, len, true); }

static void cb_bell(rfbClient* c)
{
	JNIEnv* env = env_get();
	(*env)->CallVoidMethod(env, self(c)->cb, m_bell);
	clear_exc(env);
}

static void cb_screen(rfbClient* c, int index, int count, int x, int y, int w, int h)
{
	vnc_t* v = self(c);
	if (index < 0 || index >= 16)
		return;
	int* s = &v->screens[index * 4];
	s[0] = x, s[1] = y, s[2] = w, s[3] = h;
	if (index != count - 1)
		return;
	JNIEnv* env = env_get();
	jintArray arr = (*env)->NewIntArray(env, count * 4);
	if (arr)
	{
		(*env)->SetIntArrayRegion(env, arr, 0, count * 4, v->screens);
		(*env)->CallVoidMethod(env, v->cb, m_screens, arr);
		(*env)->DeleteLocalRef(env, arr);
	}
	clear_exc(env);
}

static rfbBool cb_cert(rfbClient* c, const char* subject, time_t from, time_t until,
                       const uint8_t* fp, size_t fplen)
{
	vnc_t* v = self(c);
	JNIEnv* env = env_get();
	jbyteArray jsub = (*env)->NewByteArray(env, (jsize)strlen(subject ? subject : ""));
	jbyteArray jfp = (*env)->NewByteArray(env, (jsize)fplen);
	jboolean ok = JNI_FALSE;
	if (jsub && jfp)
	{
		if (subject)
			(*env)->SetByteArrayRegion(env, jsub, 0, (jsize)strlen(subject), (const jbyte*)subject);
		(*env)->SetByteArrayRegion(env, jfp, 0, (jsize)fplen, (const jbyte*)fp);
		ok = (*env)->CallBooleanMethod(env, v->cb, m_cert, jsub, (jlong)from, (jlong)until, jfp);
	}
	if (clear_exc(env))
		ok = JNI_FALSE;
	v->cert_rejected = (ok != JNI_TRUE);
	return ok == JNI_TRUE;
}

/* Java String -> szabványos UTF-8 (nem a JNI módosított változata) */
static char* dup_utf8(JNIEnv* env, jbyteArray a)
{
	if (!a)
		return strdup("");
	const jsize n = (*env)->GetArrayLength(env, a);
	char* s = malloc((size_t)n + 1);
	if (!s)
		return NULL;
	(*env)->GetByteArrayRegion(env, a, 0, n, (jbyte*)s);
	s[n] = 0;
	return s;
}

/* Kotlin adja a { felhasználó, jelszó } párt; null = a felhasználó megszakította. */
static bool ask_credentials(vnc_t* v, bool need_user, char** user, char** pass)
{
	JNIEnv* env = env_get();
	jobjectArray r = (*env)->CallObjectMethod(env, v->cb, m_cred, (jboolean)need_user);
	if (clear_exc(env) || !r)
	{
		v->cred_cancelled = true;
		return false;
	}
	jbyteArray u = (*env)->GetObjectArrayElement(env, r, 0);
	jbyteArray p = (*env)->GetObjectArrayElement(env, r, 1);
	if (user)
		*user = dup_utf8(env, u);
	*pass = dup_utf8(env, p);
	(*env)->DeleteLocalRef(env, r);
	return *pass != NULL;
}

static char* cb_password(rfbClient* c)
{
	char* pass = NULL;
	return ask_credentials(self(c), false, NULL, &pass) ? pass : NULL;
}

static rfbCredential* cb_credential(rfbClient* c, int type)
{
	vnc_t* v = self(c);
	rfbCredential* cr = calloc(1, sizeof(*cr));
	if (!cr)
		return NULL;
	if (type == rfbCredentialTypeUser)
	{
		if (ask_credentials(v, true, &cr->userCredential.username, &cr->userCredential.password))
			return cr;
		free(cr);
		return NULL;
	}
	if (type == rfbCredentialTypeX509)
	{
		cr->x509Credential.x509CrlVerifyMode = rfbX509CrlVerifyNone;
		if (v->has_fp)
		{
			cr->x509Credential.x509ExpectedFingerprint = malloc(32);
			if (cr->x509Credential.x509ExpectedFingerprint)
				memcpy(cr->x509Credential.x509ExpectedFingerprint, v->fingerprint, 32);
		}
		return cr;
	}
	free(cr);
	return NULL;
}

/* ---- JNI ---- */
JNI(jlong, nativeCreate)(JNIEnv* env, jclass cls, jobject cb, jint depth)
{
	vnc_t* v = calloc(1, sizeof(*v));
	if (!v)
		return 0;
	pthread_mutexattr_t a;
	pthread_mutexattr_init(&a);
	pthread_mutexattr_settype(&a, PTHREAD_MUTEX_RECURSIVE);
	pthread_mutex_init(&v->wlock, &a);
	pthread_mutexattr_destroy(&a);
	pthread_mutex_init(&v->fblock, NULL);
	pthread_mutex_init(&v->loglock, NULL);
	v->bpp = depth == 16 ? 16 : 32;
	v->dx1 = v->dy1 = INT32_MAX;

	rfbClient* c = v->bpp == 16 ? rfbGetClient(5, 3, 2) : rfbGetClient(8, 3, 4);
	if (!c)
	{
		free(v);
		return 0;
	}
	v->c = c;
	v->cb = (*env)->NewGlobalRef(env, cb);
	rfbClientSetClientData(c, &g_tag, v);

	/* memóriában közvetlenül Android ARGB_8888 (R,G,B,A) illetve RGB_565 elrendezés */
	if (v->bpp == 16)
	{
		c->format.depth = 16;
		c->format.redShift = 11, c->format.greenShift = 5, c->format.blueShift = 0;
		c->format.redMax = 31, c->format.greenMax = 63, c->format.blueMax = 31;
	}
	else
	{
		c->format.depth = 24;
		c->format.redShift = 0, c->format.greenShift = 8, c->format.blueShift = 16;
	}
	c->programName = "TavAsztal";
	c->canHandleNewFBSize = TRUE;
	c->MallocFrameBuffer = cb_malloc;
	c->GotFrameBufferUpdate = cb_rect;
	c->FinishedFrameBufferUpdate = cb_finished;
	c->GotCursorShape = cb_cursor;
	c->GotXCutText = cb_cut;
	c->GotXCutTextUTF8 = cb_cut8;
	c->Bell = cb_bell;
	c->GetPassword = cb_password;
	c->GetCredential = cb_credential;
	c->GetX509CertFingerprintMismatchDecision = cb_cert;
	c->GotExtDesktopScreen = cb_screen;

	v->ops = rfbDefaultSocketOps;
	v->ops.send = op_send;
	rfbClientSetSocketOps(c, &v->ops);
	return (jlong)(intptr_t)v;
}

JNI(void, nativeConfigure)(JNIEnv* env, jclass cls, jlong h, jbyteArray host, jint port,
                           jbyteArray encodings, jint compress, jint quality,
                           jboolean remoteCursor, jbyteArray fp, jint timeout)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	rfbClient* c = v->c;
	free(c->serverHost);
	c->serverHost = dup_utf8(env, host);
	c->serverPort = port;
	/* az encodingsString-et a könyvtár nem szabadítja fel; a folyamat élettartamára néhány bájt */
	c->appData.encodingsString = dup_utf8(env, encodings);
	c->appData.compressLevel = compress;
	c->appData.qualityLevel = quality;
	c->appData.enableJPEG = quality >= 0;
	c->appData.useRemoteCursor = remoteCursor;
	c->appData.shareDesktop = TRUE;
	c->connectTimeout = (unsigned)timeout;
	c->readTimeout = 30;
	if (fp && (*env)->GetArrayLength(env, fp) == 32)
	{
		(*env)->GetByteArrayRegion(env, fp, 0, 32, (jbyte*)v->fingerprint);
		v->has_fp = true;
	}
}

/* 0 = siker, 1 = hálózat, 2 = kézfogás/hitelesítés, 3 = tanúsítvány elutasítva, 4 = megszakítva */
JNI(jint, nativeConnect)(JNIEnv* env, jclass cls, jlong h)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	if (!rfbClientConnect(v->c))
		return atomic_load(&v->stop) ? 4 : 1;
	tune_socket(v->c);
	if (atomic_load(&v->stop))
		return 4;
	if (!rfbClientInitialise(v->c))
	{
		if (v->cert_rejected)
			return 3;
		if (v->cred_cancelled || atomic_load(&v->stop))
			return 4;
		return 2;
	}
	return 0;
}

static bool tls_pending(rfbClient* c)
{
	if (!c->tlsSession)
		return false;
	pthread_mutex_lock(&c->tlsRwMutex);
	const bool r = SSL_pending((SSL*)c->tlsSession) > 0;
	pthread_mutex_unlock(&c->tlsRwMutex);
	return r;
}

/* Egy várakozás + a beérkezett üzenetek feldolgozása. false = a kapcsolat megszakadt. */
JNI(jboolean, nativePoll)(JNIEnv* env, jclass cls, jlong h, jint timeoutMs)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	rfbClient* c = v->c;
	if (atomic_load(&v->stop))
		return JNI_FALSE;
	int n = tls_pending(c) ? 1 : WaitForMessage(c, (unsigned)timeoutMs * 1000u);
	if (n < 0)
		return errno == EINTR ? JNI_TRUE : JNI_FALSE;
	/* legfeljebb néhány üzenet egyben, hogy a várakozó küldések sorra kerüljenek */
	for (int i = 0; n > 0 && i < 16; i++)
	{
		if (atomic_load(&v->stop) || !HandleRFBServerMessage(c))
			return JNI_FALSE;
		n = (c->buffered > 0 || tls_pending(c)) ? 1 : 0;
	}
	return JNI_TRUE;
}

JNI(void, nativeStop)(JNIEnv* env, jclass cls, jlong h)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	atomic_store(&v->stop, true);
	if (v->c->sock != RFB_INVALID_SOCKET)
		shutdown(v->c->sock, SHUT_RDWR); /* felébreszti az olvasó szálat */
}

/* Csak a hálózati szálról, a leállás után; a hívó garantálja, hogy más szál már nem küld. */
JNI(void, nativeDestroy)(JNIEnv* env, jclass cls, jlong h)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	rfbClient* c = v->c;
	uint8_t* fb = c->frameBuffer;
	c->clientData->data = NULL; /* a v-t mi szabadítjuk fel, a naplózás addig se nyúljon hozzá */
	/* a socketzárás még a v->ops-on megy át, ezért a v-t csak ezután szabad elengedni */
	free(c->clientData);
	c->clientData = NULL;
	rfbClientCleanup(c);
	pthread_mutex_lock(&v->fblock);
	free(fb);
	v->c = NULL;
	pthread_mutex_unlock(&v->fblock);
	(*env)->DeleteGlobalRef(env, v->cb);
	pthread_mutex_destroy(&v->wlock);
	pthread_mutex_destroy(&v->fblock);
	pthread_mutex_destroy(&v->loglock);
	OPENSSL_cleanse(v->fingerprint, sizeof(v->fingerprint));
	free(v);
}

JNI(jboolean, nativePointer)(JNIEnv* env, jclass cls, jlong h, jint x, jint y, jint buttons)
{
	/* a zár nélkül TLS-en beékelődhetne egy több részletben küldött vágólap- vagy méretüzenetbe */
	vnc_t* v = (vnc_t*)(intptr_t)h;
	pthread_mutex_lock(&v->wlock);
	const rfbBool ok = SendPointerEvent(v->c, x, y, buttons);
	pthread_mutex_unlock(&v->wlock);
	return ok ? JNI_TRUE : JNI_FALSE;
}

JNI(jboolean, nativeKey)(JNIEnv* env, jclass cls, jlong h, jint keysym, jboolean down)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	pthread_mutex_lock(&v->wlock);
	const rfbBool ok = SendKeyEvent(v->c, (uint32_t)keysym, down);
	pthread_mutex_unlock(&v->wlock);
	return ok ? JNI_TRUE : JNI_FALSE;
}

/* Csak a hálózati szálról. Bővített (UTF-8) vágólap, ha a kiszolgáló tudja, különben Latin-1. */
JNI(jboolean, nativeClipboard)(JNIEnv* env, jclass cls, jlong h, jbyteArray utf8, jbyteArray latin1)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	rfbBool ok = FALSE;
	pthread_mutex_lock(&v->wlock);
	char* s = dup_utf8(env, utf8);
	if (s)
		ok = SendClientCutTextUTF8(v->c, s, (int)strlen(s));
	free(s);
	if (!ok)
	{
		s = dup_utf8(env, latin1);
		if (s)
			ok = SendClientCutText(v->c, s, (int)strlen(s));
		free(s);
	}
	pthread_mutex_unlock(&v->wlock);
	return ok ? JNI_TRUE : JNI_FALSE;
}

/* Csak a hálózati szálról. */
JNI(jboolean, nativeResize)(JNIEnv* env, jclass cls, jlong h, jint w, jint ht)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	if (v->c->screen.width == 0)
		return JNI_FALSE; /* a kiszolgáló nem jelezte az ExtendedDesktopSize támogatását */
	pthread_mutex_lock(&v->wlock);
	const rfbBool ok = SendExtDesktopSize(v->c, (uint16_t)w, (uint16_t)ht);
	pthread_mutex_unlock(&v->wlock);
	return ok ? JNI_TRUE : JNI_FALSE;
}

JNI(jboolean, nativeRefresh)(JNIEnv* env, jclass cls, jlong h)
{
	rfbClient* c = ((vnc_t*)(intptr_t)h)->c;
	return SendFramebufferUpdateRequest(c, 0, 0, c->width, c->height, FALSE) ? JNI_TRUE : JNI_FALSE;
}

JNI(jboolean, nativeCopy)(JNIEnv* env, jclass cls, jlong h, jobject bitmap, jint x, jint y, jint w,
                          jint ht)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	AndroidBitmapInfo info;
	void* px = NULL;
	if (AndroidBitmap_getInfo(env, bitmap, &info) < 0)
		return JNI_FALSE;
	const int want = v->bpp == 16 ? ANDROID_BITMAP_FORMAT_RGB_565 : ANDROID_BITMAP_FORMAT_RGBA_8888;
	if (info.format != want)
		return JNI_FALSE;

	jboolean ok = JNI_FALSE;
	pthread_mutex_lock(&v->fblock);
	rfbClient* c = v->c;
	if (c && c->frameBuffer && (int)info.width == c->width && (int)info.height == c->height &&
	    AndroidBitmap_lockPixels(env, bitmap, &px) == 0)
	{
		if (x < 0) { w += x; x = 0; }
		if (y < 0) { ht += y; y = 0; }
		if (x + w > c->width) w = c->width - x;
		if (y + ht > c->height) ht = c->height - y;
		const size_t bytes = (size_t)v->bpp / 8, srcStride = (size_t)c->width * bytes;
		for (int r = 0; r < ht && w > 0; r++)
		{
			const uint8_t* s = c->frameBuffer + (size_t)(y + r) * srcStride + (size_t)x * bytes;
			uint8_t* d = (uint8_t*)px + (size_t)(y + r) * info.stride + (size_t)x * bytes;
			if (bytes == 2)
				memcpy(d, s, (size_t)w * 2);
			else
			{
				const uint32_t* sp = (const uint32_t*)s;
				uint32_t* dp = (uint32_t*)d;
				for (int i = 0; i < w; i++)
					dp[i] = sp[i] | 0xFF000000u;
			}
		}
		AndroidBitmap_unlockPixels(env, bitmap);
		ok = JNI_TRUE;
	}
	pthread_mutex_unlock(&v->fblock);
	return ok;
}

/* { authScheme, subAuthScheme, TLS él-e, bővített vágólap, átméretezhető } */
JNI(jintArray, nativeInfo)(JNIEnv* env, jclass cls, jlong h)
{
	rfbClient* c = ((vnc_t*)(intptr_t)h)->c;
	const jint i[5] = { (jint)c->authScheme, (jint)c->subAuthScheme, c->tlsSession != NULL,
		                c->extendedClipboardServerCapabilities != 0, c->screen.width != 0 };
	jintArray a = (*env)->NewIntArray(env, 5);
	if (a)
		(*env)->SetIntArrayRegion(env, a, 0, 5, i);
	return a;
}

static jbyteArray bytes_of(JNIEnv* env, const char* s)
{
	const jsize n = s ? (jsize)strlen(s) : 0;
	jbyteArray a = (*env)->NewByteArray(env, n);
	if (a && n)
		(*env)->SetByteArrayRegion(env, a, 0, n, (const jbyte*)s);
	return a;
}
JNI(jbyteArray, nativeDesktopName)(JNIEnv* env, jclass cls, jlong h)
{
	return bytes_of(env, ((vnc_t*)(intptr_t)h)->c->desktopName);
}
JNI(jbyteArray, nativeLastLog)(JNIEnv* env, jclass cls, jlong h)
{
	vnc_t* v = (vnc_t*)(intptr_t)h;
	char line[sizeof(v->log)];
	pthread_mutex_lock(&v->loglock);
	memcpy(line, v->log, sizeof(line));
	pthread_mutex_unlock(&v->loglock);
	return bytes_of(env, line);
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved)
{
	JNIEnv* env;
	g_vm = vm;
	/* A libvncclient a VNC-jelszó DES-éhez betölti, majd elengedi a szolgáltatókat. Az OpenSSL ezután már nem
	 * tölti be magától az alapértelmezettet, így a folyamatban minden további TLS (az RDP-é is) meghiúsulna.
	 * Az itt szerzett hivatkozás a folyamat végéig életben tartja őket. */
	if (!OSSL_PROVIDER_load(NULL, "default") || !OSSL_PROVIDER_load(NULL, "legacy"))
		__android_log_print(ANDROID_LOG_ERROR, "tavasztal-vnc", "Az OpenSSL-szolgáltatók nem tölthetők be");
	if ((*vm)->GetEnv(vm, (void**)&env, JNI_VERSION_1_6) != JNI_OK)
		return -1;
	jclass k = (*env)->FindClass(env, "hu/tavasztal/vnc/VncCallbacks");
	if (!k)
		return -1;
	m_size = (*env)->GetMethodID(env, k, "onSize", "(II)V");
	m_update = (*env)->GetMethodID(env, k, "onUpdate", "(IIII)V");
	m_cursor = (*env)->GetMethodID(env, k, "onCursor", "([IIIII)V");
	m_clip = (*env)->GetMethodID(env, k, "onClipboard", "([BZ)V");
	m_bell = (*env)->GetMethodID(env, k, "onBell", "()V");
	m_cert = (*env)->GetMethodID(env, k, "onCertificate", "([BJJ[B)Z");
	m_cred = (*env)->GetMethodID(env, k, "onCredentials", "(Z)[[B");
	m_screens = (*env)->GetMethodID(env, k, "onScreens", "([I)V");
	if (!m_size || !m_update || !m_cursor || !m_clip || !m_bell || !m_cert || !m_cred || !m_screens)
		return -1;
	rfbClientLogWithClient = log_info;
	rfbClientErrWithClient = log_err;
	return JNI_VERSION_1_6;
}
