package pl.creators.rynekbot.rdzen;

/**
 * @param cena       cena za całą ofertę
 * @param wystawiono chwila wystawienia w ms albo 0, gdy nieznana
 * @param tolerancja o ile ms ten czas może się różnić między odczytami (0 = dokładna data)
 */
public record Oferta(String nick, int ilosc, double cena, long wystawiono, long tolerancja, String zaklecia,
		boolean swoja) {
	public double zaSztuke() {
		return cena / Math.max(1, ilosc);
	}

	String grupa() {
		return nick + "|" + ilosc + "|" + Tekst.liczba(cena) + "|" + zaklecia;
	}
}
