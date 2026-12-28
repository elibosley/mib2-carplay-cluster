package com.wlcp.hmi;

import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * A car-data recording (CarRecorder, `wireless/unit.sh cardata`) back into the car's own objects, for the desk checks:
 * each line becomes the listener method and its arguments, made with the classes in lsd.jar, and play() calls them on a
 * listener in the recorded order. Lines starting with # are the recorder's notes and are skipped.
 */
public final class CarReplay {
    /** one line: when, which service, which method of its listener, and the arguments */
    public static final class Update {
        public final long ms;
        public final String service;
        public final Method method;
        public final Object[] args;

        Update(long ms, String service, Method method, Object[] args) { this.ms = ms; this.service = service; this.method = method; this.args = args; }
    }

    public final List<Update> updates = new ArrayList<>();
    public final List<String> notes = new ArrayList<>();

    public static CarReplay read(Path file) throws Exception {
        CarReplay r = new CarReplay();
        int at = 0;
        for (String line : Files.readAllLines(file, StandardCharsets.ISO_8859_1)) {
            at++;
            if (line.isEmpty()) continue;
            if (line.startsWith("#")) { r.notes.add(line); continue; }
            try { r.updates.add(line(line)); }
            catch (Exception e) { throw new IllegalArgumentException(file + ":" + at + ": " + e.getMessage(), e); }
        }
        return r;
    }

    /** the listener interface of a service by its short name ("CarKombi") */
    public static Class<?> listenerOf(String service) throws ClassNotFoundException {
        for (String s : CarRecorder.SERVICES)
            if (CarRecorder.shortName(s).equals(service)) return Class.forName("org.dsi.ifc." + s + "Listener");
        throw new ClassNotFoundException("no service " + service);
    }

    static Update line(String line) throws Exception {
        P p = new P(line);
        long ms = Long.parseLong(p.word());
        String service = p.word(), name = p.word();
        List<String> raw = new ArrayList<>();
        int start;
        while (p.more()) { start = p.i; p.skipValue(); raw.add(line.substring(start, p.i)); if (p.more()) p.expect(' '); }
        Method m = null;
        for (Method c : listenerOf(service).getMethods())
            if (c.getName().equals(name) && c.getParameterCount() == raw.size()) m = c;
        if (m == null) throw new NoSuchMethodException(service + "." + name + " with " + raw.size() + " arguments");
        Object[] args = new Object[raw.size()];
        for (int i = 0; i < args.length; i++) {
            P a = new P(raw.get(i));
            args[i] = a.value(m.getParameterTypes()[i]);
            if (a.more()) throw new IllegalArgumentException("left over in " + raw.get(i));
        }
        return new Update(ms, service, m, args);
    }

    /** calls every update on listener (which must be the service's listener; others are left out); returns how many */
    public int play(String service, Object listener) throws Exception {
        int n = 0;
        for (Update u : updates) if (u.service.equals(service)) { u.method.invoke(listener, u.args); n++; }
        return n;
    }

    /** the parser of CarRecorder.format */
    static final class P {
        final String s;
        int i;

        P(String s) { this.s = s; }

        boolean more() { return i < s.length(); }
        char peek() { if (i >= s.length()) throw new IllegalArgumentException("ends too soon: " + s); return s.charAt(i); }
        void expect(char c) { if (peek() != c) throw new IllegalArgumentException("'" + c + "' expected at " + i + ": " + s); i++; }

        String word() {
            int st = i;
            while (i < s.length() && s.charAt(i) != ' ') i++;
            String w = s.substring(st, i);
            if (i < s.length()) i++;
            return w;
        }

        String token() {
            int st = i;
            while (i < s.length() && ",]}={ ".indexOf(s.charAt(i)) < 0) i++;
            return s.substring(st, i);
        }

        void skipValue() {
            char c = peek();
            if (c == '"') { str(); return; }
            if (c == '\'') { i += 8; return; }
            if (c == '[') { i++; while (peek() != ']') { if (peek() == ',') i++; else if (s.startsWith("...", i)) i += 3; else skipValue(); } i++; return; }
            String t = token();
            if (more() && peek() == '{') {
                i++;
                while (peek() != '}') { if (peek() == ',') i++; else if (s.startsWith("...", i)) i += 3; else { token(); expect('='); skipValue(); } }
                i++;
            } else if (t.isEmpty()) throw new IllegalArgumentException("nothing at " + i + ": " + s);
        }

        String str() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (peek() != '"') {
                char c = s.charAt(i++);
                if (c != '\\') { b.append(c); continue; }
                char e = s.charAt(i++);
                if (e == 'n') b.append('\n');
                else if (e == 'u') { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                else b.append(e);
            }
            i++;
            return b.toString();
        }

        Object value(Class<?> type) throws Exception {
            char c = peek();
            if (c == '"') return str();
            if (c == '\'') { i += 3; char v = (char) Integer.parseInt(s.substring(i, i + 4), 16); i += 5; return v; }
            if (c == '[') {
                i++;
                Class<?> t = type.isArray() ? type.getComponentType() : Object.class;
                List<Object> items = new ArrayList<>();
                while (peek() != ']') {
                    if (peek() == ',') { i++; continue; }
                    if (s.startsWith("...", i)) { i += 3; continue; }
                    items.add(value(t));
                }
                i++;
                Object a = Array.newInstance(t, items.size());
                for (int k = 0; k < items.size(); k++) Array.set(a, k, items.get(k));
                return a;
            }
            String t = token();
            if (more() && peek() == '{') {
                i++;
                Object o = Class.forName(t).getConstructor().newInstance();
                while (peek() != '}') {
                    if (peek() == ',') { i++; continue; }
                    if (s.startsWith("...", i)) { i += 3; continue; }
                    Field f = o.getClass().getField(token());
                    expect('=');
                    f.set(o, value(f.getType()));
                }
                i++;
                return o;
            }
            if (t.equals("null")) return null;
            if (type == boolean.class || type == Boolean.class) return Boolean.valueOf(t);
            if (type == byte.class || type == Byte.class) return Byte.valueOf(t);
            if (type == short.class || type == Short.class) return Short.valueOf(t);
            if (type == int.class || type == Integer.class) return Integer.valueOf(t);
            if (type == long.class || type == Long.class) return Long.valueOf(t);
            if (type == float.class || type == Float.class) return Float.valueOf(t);
            if (type == double.class || type == Double.class) return Double.valueOf(t);
            if (t.equals("true") || t.equals("false")) return Boolean.valueOf(t);
            return t.contains(".") || t.contains("E") || t.contains("N") ? (Object) Double.valueOf(t) : (Object) Long.valueOf(t);
        }
    }
}
