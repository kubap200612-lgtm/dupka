package pl.creators.rynekbot.mc;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.creators.rynekbot.mixin.HandledScreenAccessor;
import pl.creators.rynekbot.rdzen.Dziennik;
import pl.creators.rynekbot.rdzen.Konfig;
import pl.creators.rynekbot.rdzen.Parser;
import pl.creators.rynekbot.rdzen.Przedmiot;
import pl.creators.rynekbot.rdzen.Skaner;
import pl.creators.rynekbot.rdzen.Sledzik;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class RynekBot implements ClientModInitializer {
	public static final String WERSJA = "0.1.0";
	private static final Logger LOG = LoggerFactory.getLogger("RynekBot");
	private static final String KATEGORIA = "key.categories.rynekbot";

	static RynekBot instancja;

	final Path folder = FabricLoader.getInstance().getConfigDir().resolve("rynekbot");
	final Path plikUstawien = folder.resolve("ustawienia.json");
	Konfig konfig;
	Dziennik dziennik;
	Sledzik sledzik;
	Skaner skaner;
	private GraMc gra;
	private KeyBinding klawiszPanel;
	private KeyBinding klawiszStart;
	private KeyBinding klawiszDodaj;

	@Override
	public void onInitializeClient() {
		instancja = this;
		konfig = Konfig.wczytaj(plikUstawien);
		dziennik = new Dziennik(folder.resolve("rynek-dane.txt"), ZoneId.systemDefault());
		sledzik = new Sledzik(dziennik);
		try {
			sledzik.wczytaj();
		} catch (IOException e) {
			LOG.error("Nie udalo sie wczytac poprzednich danych", e);
		}

		klawiszPanel = klawisz("key.rynekbot.panel", GLFW.GLFW_KEY_J);
		klawiszStart = klawisz("key.rynekbot.start", GLFW.GLFW_KEY_K);
		klawiszDodaj = klawisz("key.rynekbot.dodaj", GLFW.GLFW_KEY_B);

		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientReceiveMessageEvents.GAME.register((wiadomosc, pasek) -> czat(wiadomosc.getString()));
		HudRenderCallback.EVENT.register((ctx, licznik) -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.currentScreen == null && skaner != null && skaner.dziala()) rysujStatus(ctx, mc);
		});
		ScreenEvents.AFTER_INIT.register((mc, ekran, szer, wys) -> {
			if (!(ekran instanceof GenericContainerScreen) && !(ekran instanceof InventoryScreen)) return;
			ScreenKeyboardEvents.afterKeyPress(ekran).register((e, klawisz, skan, mod) -> klawiszWOknie(mc, e, klawisz, skan));
			ScreenEvents.afterRender(ekran).register((e, ctx, x, y, delta) -> {
				if (skaner != null && skaner.wTrakcieSkanu()) rysujStatus(ctx, mc);
			});
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
			if (skaner != null) skaner.stop(System.currentTimeMillis(), "zamknięcie gry");
			dziennik.close();
		});
	}

	private static KeyBinding klawisz(String nazwa, int kod) {
		return KeyBindingHelper.registerKeyBinding(new KeyBinding(nazwa, InputUtil.Type.KEYSYM, kod, KATEGORIA));
	}

	private void tick(MinecraftClient mc) {
		if (skaner == null) {
			gra = new GraMc(mc);
			skaner = new Skaner(gra, konfig, dziennik, sledzik);
		}
		long teraz = System.currentTimeMillis();
		while (klawiszPanel.wasPressed()) {
			if (mc.currentScreen == null) mc.setScreen(new EkranPanel(this));
		}
		while (klawiszStart.wasPressed()) {
			if (mc.currentScreen == null) przelacz(mc);
		}
		try {
			skaner.tick(teraz);
		} catch (RuntimeException e) {
			LOG.error("Blad skanera", e);
			dziennik.blad(teraz, null, "błąd programu", e + " @ " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : "?"));
			skaner.stop(teraz, "błąd programu");
		}
		dziennik.tick(teraz);
	}

	void przelacz(MinecraftClient mc) {
		long teraz = System.currentTimeMillis();
		if (skaner.dziala()) skaner.stop(teraz, "");
		else skaner.start(teraz);
		powiedz(mc, skaner.dziala() ? "Skanowanie włączone" : skaner.status(), skaner.dziala() ? Formatting.GREEN : Formatting.YELLOW);
	}

	private void klawiszWOknie(MinecraftClient mc, Screen ekran, int klawisz, int skan) {
		if (skaner == null) return;
		if (klawiszStart.matchesKey(klawisz, skan) && skaner.dziala()) {
			przelacz(mc);
		} else if (klawiszDodaj.matchesKey(klawisz, skan) && !skaner.wTrakcieSkanu() && ekran instanceof HandledScreen<?>) {
			Slot slot = ((HandledScreenAccessor) ekran).rynekbot$getFocusedSlot();
			if (slot != null && !slot.getStack().isEmpty()) dodaj(mc, slot.getStack());
		}
	}

	private void dodaj(MinecraftClient mc, ItemStack stos) {
		Przedmiot p = Przedmiot.z(GraMc.pozycja(0, stos));
		for (Przedmiot x : konfig.przedmioty) {
			if (x.klucz.equals(p.klucz)) {
				powiedz(mc, "Już obserwujesz: " + p.nazwa, Formatting.YELLOW);
				return;
			}
		}
		konfig.przedmioty.add(p);
		zapiszUstawienia();
		dziennik.linia("DODANY", System.currentTimeMillis(), p, "id=" + p.id, "styl=" + p.styl, "zakl=" + p.zaklecia,
				"dodatek=" + p.dodatek, "szukaj=" + p.szukaj);
		powiedz(mc, "Dodano: " + p.nazwa, Formatting.GREEN);
	}

	void usun(Przedmiot p) {
		konfig.przedmioty.remove(p);
		sledzik.zapomnij(p, System.currentTimeMillis());
		zapiszUstawienia();
	}

	void zapiszUstawienia() {
		try {
			konfig.zapisz(plikUstawien);
		} catch (IOException e) {
			LOG.error("Nie udalo sie zapisac ustawien", e);
			dziennik.ostatniBlad = "Nie mogę zapisać ustawień: " + e.getMessage();
			dziennik.bledy++;
		}
	}

	private void czat(String tekst) {
		if (Parser.toSprzedaz(tekst)) dziennik.linia("SPRZEDAZ", System.currentTimeMillis(), null, "tresc=" + tekst);
	}

	private static void powiedz(MinecraftClient mc, String tekst, Formatting kolor) {
		if (mc.player != null) mc.player.sendMessage(Text.literal("[RynekBot] " + tekst).formatted(kolor), false);
	}

	static String temu(long ms) {
		if (ms <= 0) return "jeszcze nie";
		long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
		return s < 60 ? s + " s temu" : s < 3600 ? s / 60 + " min temu" : s / 3600 + " h temu";
	}

	private void rysujStatus(DrawContext ctx, MinecraftClient mc) {
		int ofert = 0;
		for (Przedmiot p : konfig.przedmioty) ofert += sledzik.aktywnych(p);
		List<String> linie = new ArrayList<>();
		linie.add("RynekBot " + WERSJA + " - zbieram dane");
		linie.add(skaner.status());
		linie.add("Skany: " + skaner.pelnych + " pełnych, " + skaner.szybkich + " szybkich");
		linie.add("Oferty: " + ofert + "   Zniknęło: " + sledzik.znikniec);
		if (dziennik.bledy > 0) linie.add("Błędy: " + dziennik.bledy + " (" + dziennik.ostatniBlad + ")");
		linie.add(klawiszStart.getBoundKeyLocalizedText().getString() + " - zatrzymaj");
		int szer = 0;
		for (int i = 0; i < linie.size(); i++) {
			String l = mc.textRenderer.trimToWidth(linie.get(i), 240);
			linie.set(i, l);
			szer = Math.max(szer, mc.textRenderer.getWidth(l));
		}
		ctx.fill(4, 4, szer + 12, 8 + linie.size() * 11, 0xB0101418);
		for (int i = 0; i < linie.size(); i++) {
			boolean blad = linie.get(i).startsWith("Błęd") || linie.get(i).startsWith("Błąd");
			int kolor = i == 0 ? 0xFF7CE38B : blad ? 0xFFFF9B8A : 0xFFE6E6E6;
			ctx.drawTextWithShadow(mc.textRenderer, linie.get(i), 8, 8 + i * 11, kolor);
		}
	}
}
