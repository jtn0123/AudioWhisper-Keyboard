package com.jtn0123.audiowhisper.render;

import android.content.Context;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Read-aloud's follow-along check (E49): wraps the reader service's host, and each voice it makes,
 * so every block a reading queues is counted and hashed on its way to the voice. Everything else
 * passes through unchanged, so the reading runs, scrolls and speaks as it always does.
 *
 * Holds only each block's UTF-16 length and SHA-256, and how many times the screen was walked;
 * never the text.
 */
final class ReaderTap {
    private static final List<Integer> units = new ArrayList<>();
    private static final List<String> hashes = new ArrayList<>();
    private static int walks;

    private ReaderTap() { }

    /** Wraps the running service's host, once, and forgets what an earlier reading queued. */
    static void install() {
        try {
            Field serviceField = com.jtn0123.audiowhisper.reader.ReadAloud.class.getDeclaredField("service");
            serviceField.setAccessible(true);
            Object service = serviceField.get(null);
            if (service == null) throw new IllegalStateException("The reader service is not connected");
            Field hostField = service.getClass().getDeclaredField("host");
            hostField.setAccessible(true);
            Object host = hostField.get(service);
            if (!Proxy.isProxyClass(host.getClass())) {
                Class<?> type = hostField.getType();
                hostField.set(service, Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new Host(host)));
            }
            synchronized (ReaderTap.class) {
                units.clear();
                hashes.clear();
                walks = 0;
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Reader tap failed", failure);
        }
    }

    /** files/reader-heard.json: the blocks queued since [install], by length and hash, in order. */
    static synchronized void write(Context context) {
        try {
            org.json.JSONObject report = new org.json.JSONObject()
                .put("queued", hashes.size())
                .put("units", new org.json.JSONArray(units))
                .put("sha256", new org.json.JSONArray(hashes))
                .put("walks", walks);
            File pending = new File(context.getFilesDir(), "reader-heard.json.tmp");
            Files.write(pending.toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
            if (!pending.renameTo(new File(context.getFilesDir(), "reader-heard.json"))) {
                throw new IllegalStateException("Reader tap publish failed");
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Reader tap write failed", failure);
        }
    }

    private static synchronized void queued(String text) {
        units.add(text.length());
        hashes.add(sha256(text));
    }

    private static synchronized void walked() {
        walks++;
    }

    private static Object call(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    /** The reading's host: its voices are wrapped, and its walks counted. */
    private static final class Host implements InvocationHandler {
        private final Object real;

        Host(Object real) { this.real = real; }

        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            Object result = call(real, method, args);
            if ("walk".equals(method.getName())) walked();
            if (!"makeVoice".equals(method.getName())) return result;
            Class<?> voice = method.getReturnType();
            return Proxy.newProxyInstance(voice.getClassLoader(), new Class<?>[]{voice}, new Voice(result));
        }
    }

    /** A reading's voice: each block it is given is counted and hashed before it goes on. */
    private static final class Voice implements InvocationHandler {
        private final Object real;

        Voice(Object real) { this.real = real; }

        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("queue".equals(method.getName()) && args != null && args[0] instanceof String) queued((String) args[0]);
            return call(real, method, args);
        }
    }

    private static String sha256(String text) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) {
                hex.append(String.format(Locale.ROOT, "%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException("No SHA-256", failure);
        }
    }
}
