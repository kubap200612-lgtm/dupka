package pl.creators.rynekbot.rdzen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Steruje oknem rynku. Klika TYLKO dwa przyciski w dolnym rzędzie: "Następna strona" i sortowanie.
 * Nigdy nie klika ofert, więc nie może nic kupić.
 */
public final class Skaner {
	private enum Stan { WOLNY, CZEKA, PAUZA }

	private enum Przycisk { NASTEPNA, SORTOWANIE }

	private static final long LIMIT_ODPOWIEDZI = 6_000;
	private static final long LIMIT_SORTOWANIA = 1_500;
	private static final long SPOKOJ = 200;
	private static final long SPOKOJ_PUSTE = 800;
	private static final int MAKS_KLIKOW_SORTOWANIA = 7;
	private static final int MAKS_STRON_SZYBKIEGO = 3;

	private final Gra gra;
	private final Konfig konfig;
	private final Dziennik dziennik;
	private final Sledzik sledzik;

	private boolean dziala;
	private String status = "Zatrzymany";
	private Stan stan = Stan.WOLNY;
	private long nastepnaAkcja;
	private long nastepnySzybki;
	private int nieudaneZRzedu;

	// bieżące zadanie; przedmiot == null oznacza szybki skan całego rynku
	private Przedmiot przedmiot;
	private long poczatek;
	private long wyslano;
	private boolean bylaOdpowiedz;
	private long zamknieteOd;
	private String przedOferty;
	private int przedStrona;
	private String ostatniOdcisk;
	private long spokojOd;
	private long zmianaOd;
	private Przycisk doKlikniecia;

	private int strona;
	private int stron;
	private int kliknieciaSortowania;
	private int nieudaneSortowania;
	private boolean posortowane;
	private int wszystkichOfert;
	private int bezCeny;
	private final List<Oferta> zebrane = new ArrayList<>();
	private final Set<String> strefaSzybka = new HashSet<>();
	private Set<String> poprzedniSzybki = Set.of();
	private final List<Trafienie> trafieniaSzybkie = new ArrayList<>();

	public int pelnych;
	public int szybkich;
	public long ostatniSkan;

	private record Trafienie(Przedmiot p, Oferta o) {
	}

	public Skaner(Gra gra, Konfig konfig, Dziennik dziennik, Sledzik sledzik) {
		this.gra = gra;
		this.konfig = konfig;
		this.dziennik = dziennik;
		this.sledzik = sledzik;
	}

	public boolean dziala() {
		return dziala;
	}

	public String status() {
		return status;
	}

	/** Czy otwarte teraz okno należy do bota. */
	public boolean wTrakcieSkanu() {
		return dziala && stan != Stan.WOLNY;
	}

	public void start(long teraz) {
		if (dziala) return;
		if (konfig.przedmioty.isEmpty()) {
			status = "Najpierw dodaj przedmiot";
			return;
		}
		dziala = true;
		stan = Stan.WOLNY;
		nastepnaAkcja = teraz;
		nastepnySzybki = teraz;
		nieudaneZRzedu = 0;
		nieudaneSortowania = 0;
		poprzedniSzybki = Set.of();
		status = "Start";
		dziennik.linia("START", teraz, null, "przedmiotow=" + konfig.przedmioty.size(), "co_minut=" + konfig.pelnySkanMinuty);
	}

	public void stop(long teraz, String powod) {
		if (!dziala) return;
		boolean mojeOkno = stan != Stan.WOLNY && gra.widok() != null;
		dziala = false;
		stan = Stan.WOLNY;
		status = "Zatrzymany" + (powod.isEmpty() ? "" : " (" + powod + ")");
		dziennik.linia("STOP", teraz, null, "powod=" + (powod.isEmpty() ? "uzytkownik" : powod));
		dziennik.zrzuc();
		if (mojeOkno) gra.zamknij();
	}

	public void tick(long teraz) {
		if (!dziala) return;
		if (!gra.polaczony()) {
			stan = Stan.WOLNY;
			stop(teraz, "rozłączono");
			return;
		}
		switch (stan) {
			case WOLNY -> wolny(teraz);
			case CZEKA -> czeka(teraz);
			case PAUZA -> pauza(teraz);
		}
	}

	private void wolny(long teraz) {
		if (teraz < nastepnaAkcja) return;
		if (gra.cosOtwarte()) {
			status = "Czekam, aż zamkniesz okno";
			return;
		}
		Przedmiot wybrany = null;
		for (Przedmiot p : konfig.przedmioty) {
			if (p.nastepnySkan <= teraz && (wybrany == null || p.nastepnySkan < wybrany.nastepnySkan)) wybrany = p;
		}
		if (wybrany == null && !(konfig.szybkiSkan && nastepnySzybki <= teraz)) {
			status = "Czekam na kolejny skan";
			return;
		}
		przedmiot = wybrany;
		poczatek = teraz;
		strona = 1;
		stron = 0;
		kliknieciaSortowania = 0;
		posortowane = false;
		wszystkichOfert = 0;
		bezCeny = 0;
		zebrane.clear();
		strefaSzybka.clear();
		trafieniaSzybkie.clear();
		doKlikniecia = null;
		przedOferty = null;
		przedStrona = 0;
		if (wybrany != null) {
			status = "Skanuję: " + wybrany.nazwa;
			gra.komenda(konfig.komendaSzukania + " " + wybrany.szukaj);
		} else {
			status = "Szybki skan rynku";
			gra.komenda(konfig.komendaRynku);
		}
		oczekuj(teraz);
	}

	private void oczekuj(long teraz) {
		stan = Stan.CZEKA;
		wyslano = teraz;
		bylaOdpowiedz = przedOferty != null;
		zamknieteOd = 0;
		ostatniOdcisk = null;
		zmianaOd = 0;
	}

	private void czeka(long teraz) {
		Widok w = gra.widok();
		if (w == null) {
			if (bylaOdpowiedz && sprawdzZamkniecie(teraz)) return;
			if (teraz - wyslano > LIMIT_ODPOWIEDZI) nieudany(teraz, "rynek się nie otworzył", "komenda bez odpowiedzi");
			return;
		}
		zamknieteOd = 0;
		bylaOdpowiedz = true;
		int[] nr = Parser.strona(w.tytul());
		String oferty = odcisk(w);
		boolean zmienione;
		if (przedOferty == null) {
			zmienione = true;
		} else if (doKlikniecia == Przycisk.NASTEPNA && nr != null && przedStrona > 0) {
			zmienione = nr[0] != przedStrona;
		} else {
			zmienione = !oferty.equals(przedOferty);
		}
		if (!zmienione) {
			if (doKlikniecia == Przycisk.SORTOWANIE && teraz - wyslano > LIMIT_SORTOWANIA) {
				strona(w, teraz); // kolejność mogła się nie zmienić - sprawdzamy i ewentualnie klikamy dalej
			} else if (teraz - wyslano > LIMIT_ODPOWIEDZI) {
				nieudany(teraz, "strona się nie zmieniła", "strona " + strona);
			}
			return;
		}
		if (zmianaOd == 0) zmianaOd = teraz;
		if (!oferty.equals(ostatniOdcisk)) {
			ostatniOdcisk = oferty;
			spokojOd = teraz;
		}
		long spokoj = oferty.isEmpty() ? SPOKOJ_PUSTE : SPOKOJ;
		if (teraz - spokojOd >= spokoj || teraz - zmianaOd > 2_500) strona(w, teraz);
	}

	/** Zwraca true, gdy przerwano skan. */
	private boolean sprawdzZamkniecie(long teraz) {
		if (zamknieteOd == 0) zamknieteOd = teraz;
		if (teraz - zamknieteOd < 700) return false;
		stan = Stan.WOLNY;
		nastepnaAkcja = teraz + 15_000;
		status = "Okno zamknięte - wrócę za 15 s";
		return true;
	}

	private void pauza(long teraz) {
		Widok w = gra.widok();
		if (w == null) {
			sprawdzZamkniecie(teraz);
			return;
		}
		if (teraz < nastepnaAkcja) return;
		Pozycja cel = znajdzPrzycisk(w, doKlikniecia);
		if (cel == null) {
			nieudany(teraz, "przycisk zniknął", String.valueOf(doKlikniecia));
			return;
		}
		przedOferty = odcisk(w);
		int[] nr = Parser.strona(w.tytul());
		przedStrona = nr == null ? 0 : nr[0];
		gra.kliknij(w.syncId(), cel.slot(), doKlikniecia == Przycisk.SORTOWANIE ? 1 : 0);
		oczekuj(teraz);
	}

	private void zaplanujKlik(Przycisk p, long teraz) {
		doKlikniecia = p;
		stan = Stan.PAUZA;
		zamknieteOd = 0;
		nastepnaAkcja = teraz + konfig.przerwaMs;
	}

	// ---------- czytanie strony ----------

	private static boolean dolnyRzad(Widok w, Pozycja p) {
		return w.sloty() > 9 && p.slot() >= w.sloty() - 9;
	}

	private static String odcisk(Widok w) {
		StringBuilder b = new StringBuilder();
		for (Pozycja p : w.pozycje()) {
			if (!dolnyRzad(w, p) && !tlo(p)) b.append(p.slot()).append(p.id()).append(p.ilosc()).append(p.opis()).append('\n');
		}
		return b.toString();
	}

	private static boolean tlo(Pozycja p) {
		return p.id().endsWith("glass_pane") && p.opis().isEmpty();
	}

	static Pozycja znajdzPrzycisk(Widok w, Przycisk rodzaj) {
		for (Pozycja p : w.pozycje()) {
			if (!dolnyRzad(w, p)) continue;
			String n = Tekst.norm(p.nazwa());
			String wszystko = n + " " + Tekst.norm(String.join(" ", p.opis()));
			if (rodzaj == Przycisk.NASTEPNA && (n.contains("nastepna") || n.contains("next"))) return p;
			if (rodzaj == Przycisk.SORTOWANIE && wszystko.contains("najnowsz") && wszystko.contains("najstarsz")) return p;
		}
		return null;
	}

	private Oferta oferta(Pozycja p, long teraz) {
		double cena = Parser.cena(p.opis(), p.ilosc());
		if (cena < 0) return null;
		String nick = Parser.sprzedawca(p.opis());
		Parser.Czas c = Parser.wystawiono(p.opis(), teraz, dziennik.strefa());
		return new Oferta(nick, p.ilosc(), cena, c.ms(), c.tolerancja(), p.zaklecia(), nick.equalsIgnoreCase(gra.mojNick()));
	}

	private void strona(Widok w, long teraz) {
		int[] nr = Parser.strona(w.tytul());
		if (nr != null) {
			strona = nr[0];
			stron = nr[1];
		}
		List<Pozycja> gora = new ArrayList<>();
		for (Pozycja p : w.pozycje()) {
			if (dolnyRzad(w, p)) dziennik.probka(teraz, "przycisk " + Tekst.norm(p.nazwa()), p);
			else if (!tlo(p)) gora.add(p);
		}
		if (przedOferty == null) dziennikTytul(w, teraz);
		if (przedmiot == null) stronaSzybka(w, gora, teraz);
		else stronaPelna(w, gora, teraz);
	}

	private String zapisanyTytul = "";

	private void dziennikTytul(Widok w, long teraz) {
		String t = Tekst.czysty(w.tytul()).replaceAll("\\d+", "#");
		if (t.equals(zapisanyTytul) || zapisanyTytul.length() > 0 && przedmiot != null) return;
		zapisanyTytul = t;
		dziennik.linia("OKNO", teraz, null, "tytul=" + w.tytul(), "slotow=" + w.sloty());
	}

	private void sprawdzOdczyt(Pozycja p, Oferta o, Przedmiot dla, long teraz) {
		dziennik.probka(teraz, "oferta " + dla.klucz, p);
		if (o == null) {
			bezCeny++;
			dziennik.blad(teraz, dla, "nie odczytano ceny", p.nazwa() + " | " + String.join(" | ", p.opis()));
			return;
		}
		String opis = String.join(" | ", p.opis());
		if (o.nick().equals("?")) dziennik.blad(teraz, dla, "nie odczytano nicku", opis);
		if (o.wystawiono() == 0) dziennik.blad(teraz, dla, "nie odczytano czasu wystawienia", opis);
		else if (o.wystawiono() > teraz + 5 * 60_000) dziennik.blad(teraz, dla, "czas wystawienia z przyszłości (inna strefa czasowa?)", opis);
	}

	private void stronaPelna(Widok w, List<Pozycja> gora, long teraz) {
		wszystkichOfert += gora.size();
		for (Pozycja p : gora) {
			if (!przedmiot.pasuje(p)) continue;
			Oferta o = oferta(p, teraz);
			sprawdzOdczyt(p, o, przedmiot, teraz);
			if (o != null) zebrane.add(o);
		}
		if (zebrane.isEmpty() && !gora.isEmpty()) {
			dziennik.probka(teraz, "inny wynik szukania " + przedmiot.klucz, gora.get(0));
		}
		status = "Skanuję: " + przedmiot.nazwa + " (" + strona + "/" + (stron > 0 ? stron : "?") + ")";

		boolean jestPrzycisk = znajdzPrzycisk(w, Przycisk.NASTEPNA) != null;
		boolean dalej = stron > 0 ? strona < stron : jestPrzycisk && !gora.isEmpty();
		if (dalej && !jestPrzycisk) {
			nieudany(teraz, "nie widzę przycisku Następna strona", "strona " + strona + "/" + stron);
		} else if (dalej && strona >= konfig.maksStron) {
			dziennik.blad(teraz, przedmiot, "za dużo stron, skan niepełny", strona + "/" + stron);
			koniecPelnego(teraz, false);
		} else if (dalej) {
			if (stron == 0) strona++;
			zaplanujKlik(Przycisk.NASTEPNA, teraz);
		} else {
			koniecPelnego(teraz, bezCeny == 0);
		}
	}

	private void koniecPelnego(long teraz, boolean pelny) {
		Przedmiot p = przedmiot;
		zapiszPelny(teraz, pelny);
		if (pelny && zebrane.isEmpty()) {
			if (wszystkichOfert > 0) {
				dziennik.blad(teraz, p, "są oferty, ale żadna nie pasuje do przedmiotu",
						"wszystkich " + wszystkichOfert + ", dodaj przedmiot z okna rynku");
			} else {
				dziennik.blad(teraz, p, "brak wyników szukania", "szukaj=" + p.szukaj);
			}
		}
		p.ostatniSkan = teraz;
		p.widocznych = zebrane.size();
		p.znalezionych = wszystkichOfert;
		p.najtaniejZaSztuke = zebrane.stream().mapToDouble(Oferta::zaSztuke).min().orElse(0);
		if (pelny) pelnych++;
		zakoncz(teraz);
	}

	private void zapiszPelny(long teraz, boolean pelny) {
		int nowe = sledzik.skan(przedmiot, zebrane, teraz, pelny, "pelny");
		dziennik.linia("SKAN", teraz, przedmiot, "strony=" + strona + "/" + (stron > 0 ? stron : strona),
				"pelny=" + (pelny ? "tak" : "nie"), "ofert=" + zebrane.size(), "wszystkich=" + wszystkichOfert,
				"nowych=" + nowe, "ms=" + (teraz - poczatek));
	}

	// ---------- szybki skan ----------

	private void stronaSzybka(Widok w, List<Pozycja> gora, long teraz) {
		if (!posortowane) {
			if (odNajnowszych(gora, teraz)) {
				posortowane = true;
				nieudaneSortowania = 0;
			} else if (kliknieciaSortowania < MAKS_KLIKOW_SORTOWANIA && znajdzPrzycisk(w, Przycisk.SORTOWANIE) != null) {
				kliknieciaSortowania++;
				zaplanujKlik(Przycisk.SORTOWANIE, teraz);
				return;
			} else {
				nieudaneSortowania++;
				dziennik.blad(teraz, null, "nie udało się ustawić sortowania Najnowsze", "klikniec=" + kliknieciaSortowania);
				if (nieudaneSortowania >= 3) nastepnySzybki = teraz + 30 * 60_000L;
				zakoncz(teraz);
				return;
			}
		}
		boolean wspolne = false;
		for (Pozycja p : gora) {
			Oferta o = oferta(p, teraz);
			if (o == null) continue;
			wszystkichOfert++;
			String k = p.id() + "|" + p.styl() + "|" + o.grupa() + "|" + (o.tolerancja() == 0 ? o.wystawiono() : 0);
			strefaSzybka.add(k);
			wspolne |= poprzedniSzybki.contains(k);
			for (Przedmiot x : konfig.przedmioty) {
				if (x.pasuje(p)) {
					sprawdzOdczyt(p, o, x, teraz);
					trafieniaSzybkie.add(new Trafienie(x, o));
				}
			}
		}
		boolean pierwszy = poprzedniSzybki.isEmpty();
		if (!pierwszy && !wspolne && strona < MAKS_STRON_SZYBKIEGO && (stron == 0 || strona < stron)
				&& znajdzPrzycisk(w, Przycisk.NASTEPNA) != null) {
			if (stron == 0) strona++;
			zaplanujKlik(Przycisk.NASTEPNA, teraz);
			return;
		}
		int nowychNaRynku = 0;
		for (String k : strefaSzybka) if (!poprzedniSzybki.contains(k)) nowychNaRynku++;
		int nowe = 0;
		for (Przedmiot x : konfig.przedmioty) {
			List<Oferta> jego = trafieniaSzybkie.stream().filter(t -> t.p() == x).map(Trafienie::o).toList();
			if (!jego.isEmpty()) nowe += sledzik.skan(x, jego, teraz, false, "szybki");
		}
		dziennik.linia("SZYBKI", teraz, null, "stron=" + strona, "ofert=" + wszystkichOfert,
				"nowych_na_rynku=" + (pierwszy ? "?" : nowychNaRynku), "nowych_moich=" + nowe,
				"ciaglosc=" + (pierwszy ? "?" : wspolne ? "tak" : "nie"), "klikniec=" + kliknieciaSortowania,
				"ms=" + (teraz - poczatek));
		poprzedniSzybki = new HashSet<>(strefaSzybka);
		szybkich++;
		zakoncz(teraz);
	}

	/** Czy oferty są ułożone od najnowszej - sprawdzane po datach, a nie po wyglądzie przycisku. */
	private boolean odNajnowszych(List<Pozycja> gora, long teraz) {
		long poprz = Long.MAX_VALUE / 2;
		int n = 0;
		long pierwsza = 0;
		long ostatnia = 0;
		for (Pozycja p : gora) {
			Parser.Czas c = Parser.wystawiono(p.opis(), teraz, dziennik.strefa());
			if (c.ms() == 0) continue;
			if (c.ms() > poprz + c.tolerancja()) return false;
			poprz = c.ms();
			if (n++ == 0) pierwsza = c.ms();
			ostatnia = c.ms();
		}
		// same identyczne czasy niczego nie dowodzą, chyba że są świeże
		return n >= 5 && (pierwsza > ostatnia || teraz - pierwsza < 10 * 60_000);
	}

	// ---------- koniec zadania ----------

	private void zakoncz(long teraz) {
		nieudaneZRzedu = 0;
		ostatniSkan = teraz;
		status = "Czekam na kolejny skan";
		zaplanujNastepny();
		stan = Stan.WOLNY;
		nastepnaAkcja = teraz + konfig.przerwaMs;
		gra.zamknij();
	}

	private void zaplanujNastepny() {
		if (przedmiot != null) przedmiot.nastepnySkan = poczatek + konfig.pelnySkanMinuty * 60_000L;
		else nastepnySzybki = Math.max(nastepnySzybki, poczatek + konfig.szybkiSkanSekundy * 1000L);
	}

	private void nieudany(long teraz, String opis, String szczegoly) {
		dziennik.blad(teraz, przedmiot, opis, szczegoly);
		if (przedmiot != null && !zebrane.isEmpty()) zapiszPelny(teraz, false);
		zaplanujNastepny();
		nieudaneZRzedu++;
		long czekaj = Math.min(60_000, 3_000L << Math.min(5, nieudaneZRzedu - 1));
		stan = Stan.WOLNY;
		nastepnaAkcja = teraz + czekaj;
		status = "Błąd: " + opis + " - czekam " + czekaj / 1000 + " s";
		if (gra.widok() != null) gra.zamknij();
	}
}
