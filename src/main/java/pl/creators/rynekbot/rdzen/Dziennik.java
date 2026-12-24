package pl.creators.rynekbot.rdzen;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Jedyny plik z danymi. Każda linia: TYP;czas;przedmiot;pole=wartość;... */
public final class Dziennik implements AutoCloseable {
	private static final DateTimeFormatter CZAS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	private final Path plik;
	private final ZoneId strefa;
	private final Map<String, Long> ostatnieBledy = new HashMap<>();
	private final Set<String> probki = new HashSet<>();
	private BufferedWriter out;
	private long ostatniZapis;
	private boolean brudny;
	public int bledy;
	public String ostatniBlad = "";

	public Dziennik(Path plik, ZoneId strefa) {
		this.plik = plik;
		this.strefa = strefa;
	}

	public Path plik() {
		return plik;
	}

	public ZoneId strefa() {
		return strefa;
	}

	public String czas(long ms) {
		return ms <= 0 ? "?" : CZAS.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), strefa));
	}

	public long zCzasu(String s) {
		try {
			return LocalDateTime.parse(s, CZAS).atZone(strefa).toInstant().toEpochMilli();
		} catch (DateTimeParseException e) {
			return 0;
		}
	}

	static String pole(String s) {
		return s.replace(';', ',').replace('\n', ' ').replace('\r', ' ');
	}

	public void linia(String typ, long teraz, Przedmiot p, String... pola) {
		StringBuilder b = new StringBuilder(typ).append(';').append(czas(teraz)).append(';');
		if (p != null) b.append(pole(p.nazwa)).append(";klucz=").append(p.klucz);
		for (String f : pola) b.append(';').append(pole(f));
		surowa(b.toString(), teraz);
	}

	private void surowa(String linia, long teraz) {
		try {
			if (out == null) {
				Files.createDirectories(plik.getParent());
				boolean nowy = !Files.exists(plik) || Files.size(plik) == 0;
				out = Files.newBufferedWriter(plik, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
				if (nowy) {
					out.write("# RynekBot - dane rynku. Format: TYP;czas;przedmiot;pole=wartosc;...\n");
				} else {
					out.write('\n'); // gdyby ostatnia linia urwała się przy crashu gry
				}
			}
			out.write(linia);
			out.write('\n');
			brudny = true;
		} catch (IOException e) {
			bledy++;
			ostatniBlad = "Nie mogę zapisać pliku: " + e.getMessage();
		}
	}

	/** Zapisuje błąd; ten sam błąd najwyżej raz na 10 minut. */
	public void blad(long teraz, Przedmiot p, String opis, String szczegoly) {
		bledy++;
		ostatniBlad = (p == null ? "" : p.nazwa + ": ") + opis;
		String k = (p == null ? "" : p.klucz) + opis;
		Long kiedy = ostatnieBledy.get(k);
		if (kiedy != null && teraz - kiedy < 600_000) return;
		ostatnieBledy.put(k, teraz);
		linia("BLAD", teraz, p, "opis=" + opis, "szczegoly=" + szczegoly);
	}

	/** Zapisuje dokładny opis przedmiotu z okna, po jednym razie na etykietę w sesji. */
	public void probka(long teraz, String etykieta, Pozycja z) {
		if (probki.size() > 150 || !probki.add(etykieta)) return;
		String k = z.komponenty().get();
		if (k.length() > 1500) k = k.substring(0, 1500) + "...";
		linia("SUROWE", teraz, null, "co=" + etykieta, "slot=" + z.slot(), "id=" + z.id(), "ilosc=" + z.ilosc(),
				"nazwa=" + z.nazwa(), "styl=" + z.styl(), "zaklecia=" + z.zaklecia(),
				"opis=" + String.join(" | ", z.opis()), "komponenty=" + k);
	}

	/** Wywoływane co tick; na dysk trafia co 3 sekundy. */
	public void tick(long teraz) {
		if (brudny && teraz - ostatniZapis >= 3000) {
			ostatniZapis = teraz;
			zrzuc();
		}
	}

	public void zrzuc() {
		if (out == null) return;
		try {
			out.flush();
			brudny = false;
		} catch (IOException e) {
			bledy++;
			ostatniBlad = "Nie mogę zapisać pliku: " + e.getMessage();
		}
	}

	@Override
	public void close() {
		if (out == null) return;
		try {
			out.close();
		} catch (IOException ignored) {
			// gra się zamyka
		}
		out = null;
	}
}
