package pl.creators.rynekbot.mc;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import pl.creators.rynekbot.rdzen.Gra;
import pl.creators.rynekbot.rdzen.Pozycja;
import pl.creators.rynekbot.rdzen.Widok;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Połączenie skanera z prawdziwym Minecraftem. */
public final class GraMc implements Gra {
	private final MinecraftClient mc;

	public GraMc(MinecraftClient mc) {
		this.mc = mc;
	}

	@Override
	public boolean polaczony() {
		return mc.player != null && mc.world != null && mc.getNetworkHandler() != null;
	}

	@Override
	public boolean cosOtwarte() {
		return mc.currentScreen != null;
	}

	@Override
	public Widok widok() {
		ClientPlayerEntity gracz = mc.player;
		if (gracz == null || !(mc.currentScreen instanceof GenericContainerScreen)) return null;
		ScreenHandler okno = gracz.currentScreenHandler;
		if (okno == null || okno == gracz.playerScreenHandler) return null;
		List<Pozycja> pozycje = new ArrayList<>();
		int sloty = 0;
		for (Slot slot : okno.slots) {
			if (slot.inventory instanceof PlayerInventory) continue;
			sloty++;
			ItemStack stos = slot.getStack();
			if (!stos.isEmpty()) pozycje.add(pozycja(slot.id, stos));
		}
		return new Widok(okno.syncId, mc.currentScreen.getTitle().getString(), sloty, pozycje);
	}

	@Override
	public void komenda(String bezUkosnika) {
		if (mc.getNetworkHandler() != null) mc.getNetworkHandler().sendChatCommand(bezUkosnika);
	}

	@Override
	public void kliknij(int syncId, int slot, int przycisk) {
		if (mc.interactionManager == null || mc.player == null || mc.player.currentScreenHandler.syncId != syncId) return;
		mc.interactionManager.clickSlot(syncId, slot, przycisk, SlotActionType.PICKUP, mc.player);
	}

	@Override
	public void zamknij() {
		if (mc.player != null && mc.currentScreen instanceof GenericContainerScreen) mc.player.closeHandledScreen();
	}

	@Override
	public String mojNick() {
		return mc.getSession().getUsername();
	}

	public static Pozycja pozycja(int slot, ItemStack stos) {
		List<String> opis = new ArrayList<>();
		LoreComponent lore = stos.get(DataComponentTypes.LORE);
		if (lore != null) {
			for (Text linia : lore.lines()) opis.add(linia.getString());
		}
		return new Pozycja(slot, Registries.ITEM.getId(stos.getItem()).toString(), stos.getName().getString(),
				styl(stos.getName()), opis, stos.getCount(), zaklecia(stos), dodatek(stos),
				() -> stos.getComponentChanges().toString());
	}

	/** Nazwa z kolorami, np. "[#FF5555,b]Dodatkowe serce". */
	private static String styl(Text nazwa) {
		StringBuilder b = new StringBuilder();
		String[] poprzedni = {""};
		nazwa.visit((Style s, String tekst) -> {
			if (tekst.isEmpty()) return Optional.empty();
			TextColor kolor = s.getColor();
			String z = (kolor == null ? "" : String.format("#%06X", kolor.getRgb())) + (s.isBold() ? ",b" : "")
					+ (s.isItalic() ? ",i" : "") + (s.isUnderlined() ? ",u" : "");
			if (!z.equals(poprzedni[0])) {
				b.append('[').append(z).append(']');
				poprzedni[0] = z;
			}
			b.append(tekst);
			return Optional.empty();
		}, Style.EMPTY);
		return b.toString();
	}

	private static String zaklecia(ItemStack stos) {
		List<String> l = new ArrayList<>();
		dodaj(l, stos.getEnchantments());
		dodaj(l, stos.getOrDefault(DataComponentTypes.STORED_ENCHANTMENTS, ItemEnchantmentsComponent.DEFAULT));
		l.sort(null);
		return String.join(",", l);
	}

	private static void dodaj(List<String> l, ItemEnchantmentsComponent zaklecia) {
		for (var e : zaklecia.getEnchantmentEntries()) {
			l.add(e.getKey().getIdAsString().replace("minecraft:", "") + ":" + e.getIntValue());
		}
	}

	private static String dodatek(ItemStack stos) {
		StringBuilder b = new StringBuilder();
		PotionContentsComponent mikstura = stos.get(DataComponentTypes.POTION_CONTENTS);
		if (mikstura != null) mikstura.potion().ifPresent(p -> b.append("mikstura=").append(p.getIdAsString()));
		var model = stos.get(DataComponentTypes.CUSTOM_MODEL_DATA);
		if (model != null) b.append(" model=").append(model);
		return b.toString();
	}
}
