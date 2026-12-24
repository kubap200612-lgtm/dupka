package pl.creators.rynekbot.rdzen;

/** Obserwowany przedmiot (zapisywany w ustawieniach). */
public final class Przedmiot {
	public String klucz = "";
	public String nazwa = "";
	public String id = "";
	public String styl = "";
	public String zaklecia = "";
	public String dodatek = "";
	/** Co wpisać po /ah search. */
	public String szukaj = "";
	public boolean dokladneZaklecia = true;

	public transient long nastepnySkan;
	public transient long ostatniSkan;
	public transient int widocznych = -1;
	public transient int znalezionych;
	public transient int zniklo;
	public transient double najtaniejZaSztuke;

	public static Przedmiot z(Pozycja p) {
		Przedmiot w = new Przedmiot();
		w.nazwa = Tekst.czysty(p.nazwa());
		w.id = p.id();
		w.styl = p.styl();
		w.zaklecia = p.zaklecia();
		w.dodatek = p.dodatek();
		w.szukaj = domyslneSzukanie(w.nazwa);
		w.klucz = Integer.toHexString((w.id + "|" + w.styl + "|" + w.zaklecia + "|" + w.dodatek).hashCode());
		return w;
	}

	/** Nazwa bez ozdobników, np. "✦ Dodatkowe serce ✦" -> "Dodatkowe serce". */
	static String domyslneSzukanie(String nazwa) {
		String s = nazwa.replaceAll("[^\\p{L}\\p{N} '\\-+]", " ").replaceAll(" {2,}", " ").trim();
		return s.isEmpty() ? nazwa : s;
	}

	public boolean pasuje(Pozycja p) {
		return id.equals(p.id()) && styl.equals(p.styl()) && dodatek.equals(p.dodatek())
				&& (!dokladneZaklecia || zaklecia.equals(p.zaklecia()));
	}
}
