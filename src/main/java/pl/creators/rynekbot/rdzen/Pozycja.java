package pl.creators.rynekbot.rdzen;

import java.util.List;
import java.util.function.Supplier;

/**
 * Jeden przedmiot w oknie, opisany zwykłymi tekstami.
 *
 * @param styl      nazwa razem z kolorami - odróżnia prawdziwy przedmiot od przemianowanego na kowadle
 * @param zaklecia  posortowana lista zaklęć, np. "sharpness:5,unbreaking:3"
 * @param dodatek   mikstura, model itp.
 * @param komponenty pełny surowy opis, liczony tylko do diagnostyki
 */
public record Pozycja(int slot, String id, String nazwa, String styl, List<String> opis, int ilosc,
		String zaklecia, String dodatek, Supplier<String> komponenty) {
}
