package pl.creators.rynekbot.rdzen;

import java.util.List;

/** To, co widać w otwartym oknie (bez ekwipunku gracza). */
public record Widok(int syncId, String tytul, int sloty, List<Pozycja> pozycje) {
}
