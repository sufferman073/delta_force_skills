package mccfk.DeltaForce.java.client.screen;

import com.ibm.icu.text.Transliterator;

public final class PinyinHelper {
    private static final ThreadLocal<Transliterator> HAN_TO_LATIN = ThreadLocal.withInitial(
            () -> Transliterator.getInstance("Han-Latin; Latin-ASCII"));

    private PinyinHelper() {
    }

    public static char getPinyinInitial(char c) {
        return getPinyinInitial((int) c);
    }

    private static char getPinyinInitial(int codePoint) {
        if (codePoint >= 'a' && codePoint <= 'z') return (char) codePoint;
        if (codePoint >= 'A' && codePoint <= 'Z') return (char) (codePoint - 'A' + 'a');
        if (codePoint >= '0' && codePoint <= '9') return (char) codePoint;
        if (Character.UnicodeScript.of(codePoint) != Character.UnicodeScript.HAN) return '?';

        String transliterated = HAN_TO_LATIN.get().transliterate(new String(Character.toChars(codePoint)));
        for (int offset = 0; offset < transliterated.length();) {
            int letter = transliterated.codePointAt(offset);
            if (letter < 128 && Character.isLetter(letter)) {
                return Character.toLowerCase((char) letter);
            }
            offset += Character.charCount(letter);
        }
        return '?';
    }

    public static String getPinyinInitials(String text) {
        return initials(text, false);
    }

    public static String getFullPinyinInitials(String text) {
        return initials(text, true);
    }

    private static String initials(String text, boolean includeDigits) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder initials = new StringBuilder();
        text.codePoints().forEach(codePoint -> {
            if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) {
                char initial = getPinyinInitial(codePoint);
                if (initial != '?') initials.append(initial);
            } else if (Character.isLetter(codePoint) || includeDigits && Character.isDigit(codePoint)) {
                initials.appendCodePoint(Character.toLowerCase(codePoint));
            }
        });
        return initials.toString();
    }
}
