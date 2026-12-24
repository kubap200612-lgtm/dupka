package pl.creators.rynekbot.rdzen;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Odczytuje cenę, sprzedawcę i czas wystawienia z opisu oferty. */
public final class Parser {
	private static final Pattern LICZBA = Pattern.compile(
			"(\\d{1,3}(?:[ .,']\\d{3})+(?!\\d)(?:[.,]\\d{1,2}(?!\\d))?|\\d+(?:[.,]\\d+)?)\\s*(mln|mld|tys|kk|k|m|b)?(?![a-z])");
	private static final Pattern WALUTA = Pattern.compile("\\$\\s*\\d|\\d\\s*(?:k|m|mln|tys)?\\s*\\$|\\d\\s*(?:zl|monet|coins)\\b");
	private static final Pattern SLOWO_CENA = Pattern.compile("\\b(?:cena|koszt|kwota|price)\\b");
	private static final Pattern ZA_SZTUKE = Pattern.compile("/ ?szt|za szt|za 1 szt|za jedn|cena jedn|kazda szt");
	private static final Pattern DATA = Pattern.compile("\\b(\\d{1,2})[./-](\\d{1,2})(?:[./-](\\d{4}|\\d{2}))?(?!\\d)");
	private static final Pattern DATA_ISO = Pattern.compile("\\b(\\d{4})[./-](\\d{1,2})[./-](\\d{1,2})\\b");
	private static final Pattern GODZINA = Pattern.compile("(?<!\\d)(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?!\\d)");
	private static final Pattern CZAS = Pattern.compile("(\\d+)\\s*(dni|dzien|d|godz[a-z]*|h|min[a-z]*|m|sek[a-z]*|s)(?![a-z])");
	private static final Pattern NICK = Pattern.compile("(?<![A-Za-z0-9_])[A-Za-z0-9_]{3,16}(?![A-Za-z0-9_])");
	public static final long DOBA = 24L * 3600_000L;

	private Parser() {
	}

	/** Czas wystawienia: chwila w ms (0 = nieznana) i jego niedokładność. */
	public record Czas(long ms, long tolerancja) {
		static final Czas BRAK = new Czas(0, 0);
	}

	/** Cena całej oferty albo -1, gdy jej nie ma. */
	public static double cena(List<String> opis, int ilosc) {
		double zwykla = -1;
		double zaSztuke = -1;
		double zWaluta = -1;
		for (String linia : opis) {
			String n = Tekst.norm(linia);
			Matcher slowo = SLOWO_CENA.matcher(n);
			boolean jest = slowo.find();
			if (!jest && !WALUTA.matcher(n).find()) continue;
			double d = pierwszaLiczba(jest ? n.substring(slowo.end()) : n);
			if (d < 0) continue;
			if (ZA_SZTUKE.matcher(n).find()) {
				if (zaSztuke < 0) zaSztuke = d;
			} else if (jest) {
				if (zwykla < 0) zwykla = d;
			} else if (zWaluta < 0) {
				zWaluta = d;
			}
		}
		if (zwykla >= 0) return zwykla;
		if (zWaluta >= 0) return zWaluta;
		return zaSztuke >= 0 ? zaSztuke * Math.max(1, ilosc) : -1;
	}

	static double pierwszaLiczba(String n) {
		Matcher m = LICZBA.matcher(n);
		if (!m.find()) return -1;
		String t = m.group(1).trim();
		String jednostka = m.group(2);
		double mnoznik = 1;
		if (jednostka != null) {
			mnoznik = switch (jednostka) {
				case "k", "tys" -> 1e3;
				case "m", "mln", "kk" -> 1e6;
				default -> 1e9;
			};
		}
		int separatory = t.replaceAll("\\d", "").length();
		String wynik;
		if (jednostka != null && separatory == 1 && !t.contains(" ") && !t.contains("'")) {
			wynik = t.replace(',', '.');
		} else if (t.matches("\\d{1,3}(?:[ .,']\\d{3})+")) {
			wynik = t.replaceAll("[ .,']", "");
		} else {
			int ost = Math.max(t.lastIndexOf('.'), t.lastIndexOf(','));
			wynik = ost < 0 ? t.replaceAll("[ ']", "")
					: t.substring(0, ost).replaceAll("[ .,']", "") + "." + t.substring(ost + 1);
		}
		try {
			return Double.parseDouble(wynik) * mnoznik;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** Nick sprzedawcy albo "?". */
	public static String sprzedawca(List<String> opis) {
		for (String linia : opis) {
			String n = Tekst.norm(linia);
			boolean przez = n.contains("wystawion") && n.contains("przez");
			boolean slowo = n.contains("sprzedaj") || n.contains("sprzedawc") || n.contains("wlasciciel")
					|| n.contains("seller") || n.startsWith("gracz") || (n.contains("wystawil") && !n.contains("wystawiono"));
			if (!przez && !slowo || n.contains("kliknij")) continue;
			String c = Tekst.czysty(linia);
			int od = przez ? n.indexOf("przez") + 5 : c.indexOf(':') + 1;
			if (od <= 0) od = c.indexOf(' ') + 1;
			Matcher m = NICK.matcher(c.substring(Math.min(od, c.length())));
			String ostatni = null;
			while (m.find()) ostatni = m.group();
			if (ostatni != null) return ostatni;
		}
		return "?";
	}

	public static Czas wystawiono(List<String> opis, long teraz, ZoneId strefa) {
		for (String linia : opis) {
			String n = Tekst.norm(linia);
			if (!n.contains("wystaw") && !n.contains("dodano") && !n.contains("data")) continue;
			if (n.contains("przed chwila") || n.contains("teraz")) return new Czas(teraz, 120_000);
			if (n.contains("temu")) {
				Czas c = dlugosc(n);
				if (c.tolerancja > 0) return new Czas(teraz - c.ms, c.tolerancja);
			}
			long d = data(n, teraz, strefa);
			if (d > 0) return new Czas(d, 0);
		}
		for (String linia : opis) {
			String n = Tekst.norm(linia);
			if (!n.contains("wygas")) continue;
			long d = data(n, teraz, strefa);
			if (d > teraz && d - teraz <= DOBA + 60_000) return new Czas(d - DOBA, 0);
			Czas c = dlugosc(n);
			if (c.ms > 0 && c.ms <= DOBA) return new Czas(teraz + c.ms - DOBA, c.tolerancja);
		}
		return Czas.BRAK;
	}

	private static long data(String n, long teraz, ZoneId strefa) {
		Matcher g = GODZINA.matcher(n);
		if (!g.find()) return 0;
		try {
			LocalTime czas = LocalTime.of(Integer.parseInt(g.group(1)), Integer.parseInt(g.group(2)),
					g.group(3) == null ? 0 : Integer.parseInt(g.group(3)));
			LocalDateTime tu = LocalDateTime.ofInstant(Instant.ofEpochMilli(teraz), strefa);
			String reszta = n.substring(0, g.start()) + " " + n.substring(g.end());
			LocalDateTime wynik;
			Matcher iso = DATA_ISO.matcher(reszta);
			Matcher d = DATA.matcher(reszta);
			if (iso.find()) {
				wynik = LocalDate.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)),
						Integer.parseInt(iso.group(3))).atTime(czas);
			} else if (d.find()) {
				int rok = d.group(3) == null ? tu.getYear() : Integer.parseInt(d.group(3));
				if (rok < 100) rok += 2000;
				wynik = LocalDate.of(rok, Integer.parseInt(d.group(2)), Integer.parseInt(d.group(1))).atTime(czas);
				if (d.group(3) == null && wynik.isAfter(tu.plusDays(2))) wynik = wynik.minusYears(1);
			} else {
				wynik = tu.toLocalDate().atTime(czas);
				if (n.contains("wczoraj")) wynik = wynik.minusDays(1);
				else if (n.contains("wygas") && wynik.isBefore(tu)) wynik = wynik.plusDays(1);
				else if (!n.contains("wygas") && wynik.isAfter(tu.plusMinutes(10))) wynik = wynik.minusDays(1);
			}
			return wynik.atZone(strefa).toInstant().toEpochMilli();
		} catch (RuntimeException e) {
			return 0;
		}
	}

	private static Czas dlugosc(String n) {
		Matcher m = CZAS.matcher(n);
		long suma = 0;
		long najmniejsza = 0;
		while (m.find()) {
			long jedn = switch (m.group(2).charAt(0)) {
				case 'd' -> DOBA;
				case 'g', 'h' -> 3600_000L;
				case 'm' -> 60_000L;
				default -> 1000L;
			};
			suma += Long.parseLong(m.group(1)) * jedn;
			najmniejsza = jedn;
		}
		return najmniejsza == 0 ? Czas.BRAK : new Czas(suma, Math.max(6_000, najmniejsza * 2));
	}

	private static final Pattern STRONA = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");

	/** Numer strony i liczba stron z tytułu, np. "Rynek (1/9)", albo null. */
	public static int[] strona(String tytul) {
		Matcher m = STRONA.matcher(Tekst.czysty(tytul));
		return m.find() ? new int[] {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
	}

	private static final Pattern SPRZEDAZ = Pattern.compile(
			"\\btwoj[aei]?\\b.*\\b(?:sprzeda[ln]|kupi[ol]|zakupi[ol])|\\b(?:kupil|zakupil)[a]?\\b.*\\b(?:od ciebie|twoj)|\\bsprzedales\\b");

	/** Czy wiadomość z czatu mówi o sprzedaży własnego przedmiotu. */
	public static boolean toSprzedaz(String wiadomosc) {
		String n = Tekst.norm(wiadomosc);
		return n.length() < 300 && !n.contains("->") && n.matches(".*\\d.*") && SPRZEDAZ.matcher(n).find();
	}
}
