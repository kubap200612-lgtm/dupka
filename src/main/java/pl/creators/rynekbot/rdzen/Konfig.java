package pl.creators.rynekbot.rdzen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public final class Konfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public List<Przedmiot> przedmioty = new ArrayList<>();
	public int pelnySkanMinuty = 5;
	public int szybkiSkanSekundy = 30;
	public boolean szybkiSkan = true;
	public int przerwaMs = 250;
	public int maksStron = 60;
	public String komendaRynku = "ah";
	public String komendaSzukania = "ah search";

	public static Konfig wczytaj(Path plik) {
		if (Files.exists(plik)) {
			try {
				Konfig k = GSON.fromJson(Files.readString(plik, StandardCharsets.UTF_8), Konfig.class);
				if (k != null) {
					if (k.przedmioty == null) k.przedmioty = new ArrayList<>();
					k.przedmioty.removeIf(p -> p == null || p.id == null || p.klucz == null);
					k.przerwaMs = Math.max(100, k.przerwaMs);
					k.pelnySkanMinuty = Math.max(1, k.pelnySkanMinuty);
					k.szybkiSkanSekundy = Math.max(5, k.szybkiSkanSekundy);
					return k;
				}
			} catch (IOException | RuntimeException e) {
				try {
					Files.move(plik, plik.resolveSibling("ustawienia-uszkodzone.json"), StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException ignored) {
					// zaczynamy od pustych ustawień
				}
			}
		}
		return new Konfig();
	}

	public void zapisz(Path plik) throws IOException {
		Files.createDirectories(plik.getParent());
		Path tmp = plik.resolveSibling(plik.getFileName() + ".tmp");
		Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
		Files.move(tmp, plik, StandardCopyOption.REPLACE_EXISTING);
	}
}
