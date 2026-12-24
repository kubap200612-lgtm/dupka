package pl.creators.rynekbot.rdzen;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pamięta oferty między skanami i zapisuje tylko zmiany: NOWA i ZNIKLA. */
public final class Sledzik {
	static final class Stan {
		final Oferta o;
		final long pierwszy;
		long ostatni;
		long brakOd;
		int skanow = 1;
		boolean uzyta;

		Stan(Oferta o, long pierwszy) {
			this.o = o;
			this.pierwszy = pierwszy;
			this.ostatni = pierwszy;
		}

		long start() {
			return o.wystawiono() > 0 ? o.wystawiono() : pierwszy;
		}
	}

	private final Dziennik dziennik;
	private final Map<String, List<Stan>> aktywne = new HashMap<>();
	public int nowych;
	public int znikniec;

	public Sledzik(Dziennik dziennik) {
		this.dziennik = dziennik;
	}

	public int aktywnych(Przedmiot p) {
		return aktywne.getOrDefault(p.klucz, List.of()).size();
	}

	/** Usuwa przedmiot z pamięci bez zapisywania zniknięć. */
	public void zapomnij(Przedmiot p, long teraz) {
		aktywne.remove(p.klucz);
		dziennik.linia("USUNIETY", teraz, p);
	}

	/**
	 * @param pelny true tylko wtedy, gdy przeczytano wszystkie strony - tylko wtedy brak oferty coś znaczy
	 * @return ile ofert było nowych
	 */
	public int skan(Przedmiot p, List<Oferta> widziane, long teraz, boolean pelny, String zrodlo) {
		List<Stan> znane = aktywne.computeIfAbsent(p.klucz, k -> new ArrayList<>());
		Map<String, List<Stan>> grupy = new HashMap<>();
		for (Stan s : znane) grupy.computeIfAbsent(s.o.grupa(), k -> new ArrayList<>()).add(s);
		grupy.values().forEach(g -> g.sort(Comparator.comparingLong(s -> s.o.wystawiono())));

		List<Oferta> posortowane = new ArrayList<>(widziane);
		posortowane.sort(Comparator.comparingLong(Oferta::wystawiono));
		int nowe = 0;
		for (Oferta o : posortowane) {
			Stan trafiony = null;
			List<Stan> g = grupy.get(o.grupa());
			if (g != null) {
				for (Stan s : g) {
					if (taSama(s.o, o)) {
						trafiony = s;
						break;
					}
				}
			}
			if (trafiony != null) {
				g.remove(trafiony);
				trafiony.ostatni = teraz;
				trafiony.brakOd = 0;
				trafiony.skanow++;
			} else {
				znane.add(new Stan(o, teraz));
				nowe++;
				zapiszNowa(p, o, teraz, zrodlo);
			}
		}
		nowych += nowe;
		if (pelny) znikniecia(p, znane, teraz);
		return nowe;
	}

	private static boolean taSama(Oferta a, Oferta b) {
		if (a.wystawiono() == 0 || b.wystawiono() == 0) return a.wystawiono() == b.wystawiono();
		return Math.abs(a.wystawiono() - b.wystawiono()) <= Math.max(a.tolerancja(), b.tolerancja());
	}

	/** Oferta musi zniknąć w dwóch pełnych skanach z rzędu. */
	private void znikniecia(Przedmiot p, List<Stan> znane, long teraz) {
		List<Stan> zniknely = new ArrayList<>();
		for (Stan s : znane) {
			if (s.ostatni == teraz) continue;
			if (s.brakOd == 0) s.brakOd = teraz;
			else zniknely.add(s);
		}
		for (Stan s : zniknely) {
			dziennik.linia("ZNIKLA", teraz, p, "nick=" + s.o.nick(), "ilosc=" + s.o.ilosc(), "cena=" + Tekst.liczba(s.o.cena()),
					"szt=" + Tekst.liczba(s.o.zaSztuke()), "wystawiono=" + dziennik.czas(s.o.wystawiono()),
					"pierwszy=" + dziennik.czas(s.pierwszy), "ostatni=" + dziennik.czas(s.ostatni),
					"brak=" + dziennik.czas(s.brakOd), "skanow=" + s.skanow, "typ=" + typ(s, znane),
					"zakl=" + s.o.zaklecia(), "swoja=" + (s.o.swoja() ? "tak" : "nie"));
			znikniec++;
			p.zniklo++;
		}
		znane.removeAll(zniknely);
	}

	private static String typ(Stan x, List<Stan> znane) {
		if (x.o.wystawiono() > 0 && x.brakOd + x.o.tolerancja() + 60_000 >= x.o.wystawiono() + Parser.DOBA) return "WYGASLA";
		for (Stan y : znane) {
			if (y == x || y.uzyta || !y.o.nick().equals(x.o.nick()) || y.o.nick().equals("?") || y.o.ilosc() != x.o.ilosc()) continue;
			if (y.start() > x.start() && y.start() >= x.ostatni - 60_000 && y.start() <= x.brakOd + 180_000) {
				y.uzyta = true;
				return "PONOWNIE_WYSTAWIONA";
			}
		}
		return "KUPIONA_LUB_WYCOFANA";
	}

	private void zapiszNowa(Przedmiot p, Oferta o, long teraz, String zrodlo) {
		dziennik.linia("NOWA", teraz, p, "nick=" + o.nick(), "ilosc=" + o.ilosc(), "cena=" + Tekst.liczba(o.cena()),
				"szt=" + Tekst.liczba(o.zaSztuke()), "wystawiono=" + dziennik.czas(o.wystawiono()), "tol=" + o.tolerancja() / 1000,
				"zakl=" + o.zaklecia(), "swoja=" + (o.swoja() ? "tak" : "nie"), "skan=" + zrodlo);
	}

	/** Po ponownym uruchomieniu gry odtwarza trwające oferty z pliku, żeby nie zapisać ich drugi raz. */
	public void wczytaj() throws IOException {
		if (!Files.exists(dziennik.plik())) return;
		var dekoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
				.onUnmappableCharacter(CodingErrorAction.REPLACE);
		try (BufferedReader r = new BufferedReader(new InputStreamReader(Files.newInputStream(dziennik.plik()), dekoder))) {
			String l;
			while ((l = r.readLine()) != null) {
				try {
					odtworz(l);
				} catch (RuntimeException ignored) {
					// urwana lub ręcznie zmieniona linia
				}
			}
		}
	}

	private void odtworz(String l) {
		boolean nowa = l.startsWith("NOWA;");
		boolean znikla = l.startsWith("ZNIKLA;");
		boolean skan = l.startsWith("SKAN;");
		if (!nowa && !znikla && !skan && !l.startsWith("USUNIETY;")) return;
		String[] c = l.split(";", -1);
		Map<String, String> pola = new HashMap<>();
		for (int i = 3; i < c.length; i++) {
			int r = c[i].indexOf('=');
			if (r > 0) pola.put(c[i].substring(0, r), c[i].substring(r + 1));
		}
		long kiedy = dziennik.zCzasu(c[1]);
		List<Stan> lista = aktywne.computeIfAbsent(pola.get("klucz"), k -> new ArrayList<>());
		if (skan) {
			if (!"tak".equals(pola.get("pelny"))) return;
			for (Stan s : lista) {
				if (s.ostatni == kiedy) continue;
				s.ostatni = kiedy;
				s.skanow++;
			}
		} else if (nowa || znikla) {
			Oferta o = new Oferta(pola.get("nick"), Integer.parseInt(pola.get("ilosc")), Double.parseDouble(pola.get("cena")),
					dziennik.zCzasu(pola.get("wystawiono")), Long.parseLong(pola.getOrDefault("tol", "0")) * 1000,
					pola.getOrDefault("zakl", ""), "tak".equals(pola.get("swoja")));
			if (nowa) {
				lista.add(new Stan(o, kiedy));
			} else {
				for (int i = 0; i < lista.size(); i++) {
					if (lista.get(i).o.grupa().equals(o.grupa()) && lista.get(i).o.wystawiono() == o.wystawiono()) {
						lista.remove(i);
						break;
					}
				}
			}
		} else {
			lista.clear();
		}
	}
}
