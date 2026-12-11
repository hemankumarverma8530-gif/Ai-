package com.myra.ai;

import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Naam se contact dhundta hai (READ_CONTACTS permission chahiye). */
public class ContactHelper {
    public static class Contact {
        public final String name;
        public final String number;

        Contact(String name, String number) {
            this.name = name;
            this.number = number;
        }
    }

    private final Context ctx;

    public ContactHelper(Context c) {
        ctx = c.getApplicationContext();
    }

    public static boolean looksLikeNumber(String s) {
        return s != null && s.matches("[0-9+\\s\\-]{6,}");
    }

    public Contact find(String query) {
        if (query == null) return null;
        String q = query.trim();
        if (q.isEmpty()) return null;

        List<String> candidates = new ArrayList<>();
        candidates.add(q);
        String l = q.toLowerCase(Locale.ROOT);
        if (l.equals("mom") || l.equals("mummy") || l.equals("maa") || l.equals("mother") || l.equals("mama")) {
            candidates.add("mom"); candidates.add("mummy"); candidates.add("maa");
            candidates.add("mother"); candidates.add("mama");
        } else if (l.equals("dad") || l.equals("papa") || l.equals("father") || l.equals("pappa")) {
            candidates.add("dad"); candidates.add("papa"); candidates.add("father"); candidates.add("pappa");
        }
        for (String cand : candidates) {
            Contact c = lookup(cand);
            if (c != null) return c;
        }
        return null;
    }

    private Contact lookup(String q) {
        String[] proj = {
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.IS_PRIMARY};
        try (Cursor cur = ctx.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + q + "%"},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")) {
            if (cur == null) return null;
            Contact best = null;
            int bestScore = -1;
            while (cur.moveToNext()) {
                String name = cur.getString(0);
                String num = cur.getString(1);
                if (name == null || num == null) continue;
                int score = score(name, q);
                if (cur.getInt(2) != 0) score += 1;
                if (score > bestScore) {
                    bestScore = score;
                    best = new Contact(name, num);
                }
            }
            return best;
        } catch (SecurityException e) {
            return null;
        }
    }

    private int score(String name, String q) {
        String n = name.toLowerCase(Locale.ROOT);
        String s = q.toLowerCase(Locale.ROOT);
        if (n.equals(s)) return 100;
        if (n.startsWith(s)) return 50;
        for (String w : n.split("\\s+")) {
            if (w.equals(s)) return 30;
        }
        return 10;
    }
}
