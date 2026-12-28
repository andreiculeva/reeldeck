package io.github.andreiculeva.reeldeck;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * The app speaks English and Italian. Texts are written in English where they are used; assets/it.json holds
 * the Italian ones. The visuals part keeps its texts in strings.xml, which follows the same setting.
 */
public final class Tr {
    private static volatile Map<String, String> words = new HashMap<>();
    private static volatile String lang = "en";
    private static volatile Locale locale = Locale.getDefault();

    private Tr() {
    }

    /** Follows the language of the phone, or the one picked for this app. Cheap when nothing changed. */
    static void sync(Context c) {
        Locale l = c.getResources().getConfiguration().getLocales().get(0);
        locale = l;
        String want = l.getLanguage().equals("it") ? "it" : "en";
        if (want.equals(lang)) return;
        Map<String, String> m = new HashMap<>();
        if (want.equals("it")) try (InputStream in = c.getAssets().open("it.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            JSONObject j = new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8));
            for (Iterator<String> i = j.keys(); i.hasNext(); ) {
                String k = i.next();
                m.put(k, j.getString(k));
            }
        } catch (Exception e) {
            android.util.Log.e("Reeldeck", "The Italian texts could not be read", e);
        }
        words = m;
        lang = want;
    }

    public static String t(String english) {
        if (english == null) return null;
        String s = words.get(english);
        return s == null ? english : s;
    }

    /** With blanks to fill in, as in String.format. */
    public static String f(String english, Object... values) {
        return String.format(locale, t(english), values);
    }

    /** One wording for a single thing, another for several. Both may show the number with %d. */
    public static String n(int count, String one, String many) {
        return String.format(locale, t(count == 1 ? one : many), count);
    }

    public static String[] all(String... english) {
        String[] r = new String[english.length];
        for (int i = 0; i < r.length; i++) r[i] = t(english[i]);
        return r;
    }
}
