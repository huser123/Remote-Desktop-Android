/* TávAsztal – kiegészítések a FreeRDP Android JNI-hez: virtuális monitorok és
 * a felépült kapcsolat adatai. SPDX-License-Identifier: GPL-3.0-or-later */
#include <jni.h>
#include <stdio.h>

#include <freerdp/freerdp.h>
#include <freerdp/settings.h>
#include <freerdp/gdi/gdi.h>

#include "android_event.h"

/* Egymás mellé tett, azonos méretű virtuális monitorok. A parancssor-értelmezés
 * után, a kapcsolódás előtt kell hívni. */
JNIEXPORT jboolean JNICALL Java_hu_tavasztal_rdp_RdpExt_setMonitors(JNIEnv* env, jclass cls,
                                                                    jlong instance, jint count,
                                                                    jint width, jint height)
{
	freerdp* inst = (freerdp*)instance;
	if (!inst || !inst->context || count < 1 || count > 4 || width < 200 || height < 200)
		return JNI_FALSE;

	rdpSettings* s = inst->context->settings;
	rdpMonitor mon[4] = { 0 };
	for (jint i = 0; i < count; i++)
	{
		mon[i].x = i * width;
		mon[i].y = 0;
		mon[i].width = width;
		mon[i].height = height;
		mon[i].is_primary = (i == 0) ? 1 : 0;
		mon[i].orig_screen = (UINT32)i;
		mon[i].attributes.desktopScaleFactor =
		    freerdp_settings_get_uint32(s, FreeRDP_DesktopScaleFactor);
		mon[i].attributes.deviceScaleFactor =
		    freerdp_settings_get_uint32(s, FreeRDP_DeviceScaleFactor);
	}
	if (!freerdp_settings_set_monitor_def_array_sorted(s, mon, (size_t)count))
		return JNI_FALSE;
	return freerdp_settings_set_bool(s, FreeRDP_UseMultimon, count > 1) &&
	       freerdp_settings_set_bool(s, FreeRDP_ForceMultimon, count > 1) &&
	       freerdp_settings_set_bool(s, FreeRDP_HasMonitorAttributes, TRUE) &&
	       freerdp_settings_set_uint32(s, FreeRDP_DesktopWidth, (UINT32)(count * width)) &&
	       freerdp_settings_set_uint32(s, FreeRDP_DesktopHeight, (UINT32)height);
}

/* "biztonság|kodek|szélesség x magasság" – a munkamenet-információs ablakhoz. */
JNIEXPORT jstring JNICALL Java_hu_tavasztal_rdp_RdpExt_describe(JNIEnv* env, jclass cls,
                                                                jlong instance)
{
	freerdp* inst = (freerdp*)instance;
	if (!inst || !inst->context)
		return (*env)->NewStringUTF(env, "");
	const rdpSettings* s = inst->context->settings;
	const UINT32 proto = freerdp_settings_get_uint32(s, FreeRDP_SelectedProtocol);
	const char* sec = "RDP";
	if (proto & 0x00000008u)
		sec = "NLA-EX";
	else if (proto & 0x00000002u)
		sec = "NLA";
	else if (proto & 0x00000001u)
		sec = "TLS";
	const char* codec = "bitmap";
	if (freerdp_settings_get_bool(s, FreeRDP_SupportGraphicsPipeline))
		codec = freerdp_settings_get_bool(s, FreeRDP_GfxH264) ? "GFX (H.264)" : "GFX";
	else if (freerdp_settings_get_bool(s, FreeRDP_RemoteFxCodec))
		codec = "RemoteFX";
	char buf[160];
	snprintf(buf, sizeof(buf), "%s|%s|%ux%u@%u", sec, codec,
	         freerdp_settings_get_uint32(s, FreeRDP_DesktopWidth),
	         freerdp_settings_get_uint32(s, FreeRDP_DesktopHeight),
	         freerdp_settings_get_uint32(s, FreeRDP_ColorDepth));
	return (*env)->NewStringUTF(env, buf);
}

JNIEXPORT jint JNICALL Java_hu_tavasztal_rdp_RdpExt_lastError(JNIEnv* env, jclass cls,
                                                              jlong instance)
{
	freerdp* inst = (freerdp*)instance;
	if (!inst || !inst->context)
		return 0;
	return (jint)freerdp_get_last_error(inst->context);
}

/* A FreeRDP saját hívása a JNI "módosított UTF-8" alakját küldené, ami az emodzsikat elrontja. */
JNIEXPORT jboolean JNICALL Java_hu_tavasztal_rdp_RdpExt_sendClipboardUtf8(JNIEnv* env, jclass cls,
                                                                          jlong instance,
                                                                          jbyteArray utf8)
{
	freerdp* inst = (freerdp*)instance;
	if (!inst || !inst->context || !utf8)
		return JNI_FALSE;
	const jsize n = (*env)->GetArrayLength(env, utf8);
	jbyte* data = (*env)->GetByteArrayElements(env, utf8, NULL);
	if (!data)
		return JNI_FALSE;
	ANDROID_EVENT* ev = (ANDROID_EVENT*)android_event_clipboard_new(
	    data, (size_t)n, "text/plain;charset=utf-8", NULL, 0);
	(*env)->ReleaseByteArrayElements(env, utf8, data, JNI_ABORT);
	if (!ev)
		return JNI_FALSE;
	if (!android_push_event(inst, ev))
	{
		android_event_free(ev);
		return JNI_FALSE;
	}
	return JNI_TRUE;
}
