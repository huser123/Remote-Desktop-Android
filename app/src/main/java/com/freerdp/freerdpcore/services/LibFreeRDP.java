/*
   Android FreeRDP JNI Wrapper – a FreeRDP projekt LibFreeRDP.java fájljának TávAsztalhoz egyszerűsített változata.
   (A natív réteg ezt az osztálynevet és ezeket a metódus-aláírásokat keresi.)

   Copyright 2013 Thincast Technologies GmbH, Author: Martin Fleisz

   This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
   If a copy of the MPL was not distributed with this file, You can obtain one at
   http://mozilla.org/MPL/2.0/.
*/
package com.freerdp.freerdpcore.services;

import android.content.Context;
import android.graphics.Bitmap;
import java.util.concurrent.ConcurrentHashMap;

public class LibFreeRDP
{
	public interface Listener
	{
		void onConnected();
		/** Az utolsó visszahívás: a natív szál ezután már nem nyúl a példányhoz. */
		void onEnded(boolean clean);
		void onReconnecting();
		void onDesktopSize(int width, int height);
		void onGraphics(int x, int y, int width, int height);
		boolean onAuthenticate(boolean gateway, StringBuilder user, StringBuilder domain, StringBuilder password);
		int onCertificate(String host, long port, String commonName, String subject, String issuer, String fingerprint, long flags);
		void onClipboardText(String text);
		void onClipboardImage(byte[] png);
		void onPointer(int[] argb, int width, int height, int hotX, int hotY);
		void onPointerDefault();
	}

	public static final long CERT_FLAG_FP_IS_PEM = 0x200;

	private static final ConcurrentHashMap<Long, Listener> listeners = new ConcurrentHashMap<>();

	static
	{
		System.loadLibrary("freerdp-android");
		// Külön is betöltjük, hogy a JNI_OnLoad függvényeik lefussanak.
		System.loadLibrary("freerdp-client3");
		System.loadLibrary("freerdp3");
		System.loadLibrary("winpr3");
	}

	// ---- natív függvények (android_freerdp.c) ----
	private static native boolean freerdp_has_h264();
	private static native String freerdp_get_version();
	private static native long freerdp_new(Context context);
	private static native void freerdp_free(long inst);
	private static native boolean freerdp_parse_arguments(long inst, String[] args);
	private static native boolean freerdp_connect(long inst);
	private static native boolean freerdp_disconnect(long inst);
	private static native boolean freerdp_update_graphics(long inst, Bitmap bitmap, int x, int y, int width, int height);
	private static native boolean freerdp_send_cursor_event(long inst, int x, int y, int flags);
	private static native boolean freerdp_send_key_event(long inst, int keycode, boolean down);
	private static native boolean freerdp_send_unicodekey_event(long inst, int keycode, boolean down);
	private static native boolean freerdp_is_unicode_input_supported(long inst);
	private static native boolean freerdp_send_clipboard_image_data(long inst, byte[] data, String mimeType);
	private static native boolean freerdp_send_monitor_layout(long inst, int width, int height);
	private static native String freerdp_get_last_error_string(long inst);

	public static String version() { return freerdp_get_version(); }
	public static boolean hasH264() { return freerdp_has_h264(); }

	public static long create(Context context, Listener l)
	{
		long inst = freerdp_new(context);
		if (inst != 0)
			listeners.put(inst, l);
		return inst;
	}

	public static void free(long inst)
	{
		listeners.remove(inst);
		freerdp_free(inst);
	}

	public static boolean parse(long inst, String[] args) { return freerdp_parse_arguments(inst, args); }
	public static boolean connect(long inst) { return freerdp_connect(inst); }
	public static boolean disconnect(long inst) { return freerdp_disconnect(inst); }
	public static boolean copy(long inst, Bitmap b, int x, int y, int w, int h) { return freerdp_update_graphics(inst, b, x, y, w, h); }
	public static boolean mouse(long inst, int x, int y, int flags) { return freerdp_send_cursor_event(inst, x, y, flags); }
	public static boolean key(long inst, int vk, boolean down) { return freerdp_send_key_event(inst, vk, down); }
	public static boolean unicode(long inst, int utf16, boolean down) { return freerdp_send_unicodekey_event(inst, utf16, down); }
	public static boolean unicodeSupported(long inst) { return freerdp_is_unicode_input_supported(inst); }
	public static boolean clipboardImage(long inst, byte[] png) { return freerdp_send_clipboard_image_data(inst, png, "image/png"); }
	public static boolean resize(long inst, int w, int h) { return freerdp_send_monitor_layout(inst, w, h); }
	public static String lastError(long inst) { return freerdp_get_last_error_string(inst); }

	// ---- natív oldalról hívott metódusok; a nevük és az aláírásuk kötött ----
	private static void OnConnectionSuccess(long inst) { Listener l = listeners.get(inst); if (l != null) l.onConnected(); }
	private static void OnConnectionFailure(long inst) { Listener l = listeners.get(inst); if (l != null) l.onEnded(false); }
	private static void OnDisconnected(long inst) { Listener l = listeners.get(inst); if (l != null) l.onEnded(true); }
	private static void OnPreConnect(long inst) { }
	private static void OnDisconnecting(long inst) { }
	private static void OnReconnecting(long inst) { Listener l = listeners.get(inst); if (l != null) l.onReconnecting(); }

	private static void OnSettingsChanged(long inst, int width, int height, int bpp)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onDesktopSize(width, height);
	}

	private static void OnGraphicsResize(long inst, int width, int height, int bpp)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onDesktopSize(width, height);
	}

	private static void OnGraphicsUpdate(long inst, int x, int y, int width, int height)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onGraphics(x, y, width, height);
	}

	private static boolean OnAuthenticate(long inst, StringBuilder user, StringBuilder domain, StringBuilder password)
	{
		Listener l = listeners.get(inst);
		return l != null && l.onAuthenticate(false, user, domain, password);
	}

	private static boolean OnGatewayAuthenticate(long inst, StringBuilder user, StringBuilder domain, StringBuilder password)
	{
		Listener l = listeners.get(inst);
		return l != null && l.onAuthenticate(true, user, domain, password);
	}

	private static int OnVerifyCertificateEx(long inst, String host, long port, String commonName, String subject,
	                                         String issuer, String fingerprint, long flags)
	{
		Listener l = listeners.get(inst);
		return l == null ? 0 : l.onCertificate(host, port, commonName, subject, issuer, fingerprint, flags);
	}

	private static int OnVerifyChangedCertificateEx(long inst, String host, long port, String commonName, String subject,
	                                                String issuer, String fingerprint, String oldSubject, String oldIssuer,
	                                                String oldFingerprint, long flags)
	{
		return OnVerifyCertificateEx(inst, host, port, commonName, subject, issuer, fingerprint, flags);
	}

	private static boolean OnExperimentalFeature(long inst, int feature) { return true; }

	private static void OnRemoteClipboardChanged(long inst, String data)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onClipboardText(data);
	}

	private static void OnRemoteClipboardHtmlChanged(long inst, String text, String html)
	{
		OnRemoteClipboardChanged(inst, text);
	}

	private static void OnRemoteClipboardImageChanged(long inst, byte[] data)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onClipboardImage(data);
	}

	private static void OnPointerSet(long inst, int[] pixels, int width, int height, int hotX, int hotY)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onPointer(pixels, width, height, hotX, hotY);
	}

	private static void OnPointerSetNull(long inst)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onPointer(null, 0, 0, 0, 0);
	}

	private static void OnPointerSetDefault(long inst)
	{
		Listener l = listeners.get(inst);
		if (l != null) l.onPointerDefault();
	}

	// RemoteApp (RAIL): a távoli program ablakai a teljes asztalon belül látszanak, ezért külön ablakkezelés nincs.
	private static void OnRailWindowUpdate(long inst, long id, int w, int h, int[] px) { }
	private static void OnRailWindowMove(long inst, long id, int x, int y, int w, int h) { }
	private static void OnRailWindowHide(long inst, long id) { }
	private static void OnRailWindowDestroy(long inst, long id) { }
	private static void OnRailSessionEnd(long inst) { }
	private static void OnRailMonitoredDesktop(long inst, long[] ids, long active) { }
}
