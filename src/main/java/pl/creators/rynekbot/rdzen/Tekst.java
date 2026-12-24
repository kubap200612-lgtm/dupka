package pl.creators.rynekbot.rdzen;

import java.util.Locale;

/** Czyszczenie tekstów z serwera, żeby dało się w nich szukać słów. */
public final class Tekst {
	private static final String KAPITALIKI = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡxʏᴢ";
	private static final String ZWYKLE = "abcdefghijklmnopqrstuvwxyz";
	private static final String PL = "ąćęłńóśźż";
	private static final String BEZ_PL = "acelnoszz";

	private Tekst() {
	}

	/** Usuwa kody kolorów i dziwne spacje, zamienia ozdobne litery na zwykłe. Zachowuje wielkość liter. */
	public static String czysty(String s) {
		if (s == null) return "";
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '§') {
				i++;
				continue;
			}
			if (c == '\u200b' || c == '\u200c' || c == '\u200d' || c == '\ufeff') continue;
			if (c == '\n' || c == '\r' || c == '\t' || Character.isSpaceChar(c)) {
				b.append(' ');
				continue;
			}
			if (c >= '\uff01' && c <= '\uff5e') c = (char) (c - 0xfee0);
			int k = KAPITALIKI.indexOf(c);
			b.append(k >= 0 ? ZWYKLE.charAt(k) : c);
		}
		return b.toString().replaceAll(" {2,}", " ").trim();
	}

	/** Czysty tekst małymi literami i bez polskich znaków. */
	public static String norm(String s) {
		String c = czysty(s).toLowerCase(Locale.ROOT);
		StringBuilder b = new StringBuilder(c.length());
		for (int i = 0; i < c.length(); i++) {
			int k = PL.indexOf(c.charAt(i));
			b.append(k >= 0 ? BEZ_PL.charAt(k) : c.charAt(i));
		}
		return b.toString();
	}

	/** Liczba bez zbędnych zer po przecinku. */
	public static String liczba(double d) {
		if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
		String s = String.format(Locale.ROOT, "%.4f", d);
		return s.replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	/** Kwota do pokazania na ekranie, z odstępami co 3 cyfry. */
	public static String kwota(double d) {
		if (d < 1000) return String.format(Locale.ROOT, "%.2f", d).replaceAll("\\.?0+$", "");
		return String.format(Locale.ROOT, "%,.0f", d).replace(',', ' ');
	}
}
