package pl.creators.rynekbot.mc;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import pl.creators.rynekbot.rdzen.Przedmiot;

/** Ustawienia jednego przedmiotu. */
public final class EkranPrzedmiot extends Screen {
	private final RynekBot bot;
	private final Przedmiot przedmiot;
	private TextFieldWidget pole;
	private String wpisane;
	private boolean potwierdz;
	private int lewo;

	public EkranPrzedmiot(RynekBot bot, Przedmiot przedmiot) {
		super(Text.literal(przedmiot.nazwa));
		this.bot = bot;
		this.przedmiot = przedmiot;
		this.wpisane = przedmiot.szukaj;
	}

	@Override
	protected void init() {
		lewo = width / 2 - 130;
		int y = height / 2 - 50;
		pole = new TextFieldWidget(textRenderer, lewo, y, 260, 20, Text.literal("Szukana nazwa"));
		pole.setMaxLength(80);
		pole.setText(wpisane);
		pole.setChangedListener(t -> wpisane = t);
		addDrawableChild(pole);
		addDrawableChild(ButtonWidget.builder(Text.literal("Zaklęcia: " + (przedmiot.dokladneZaklecia ? "muszą być takie same" : "dowolne")), b -> {
			przedmiot.dokladneZaklecia = !przedmiot.dokladneZaklecia;
			clearAndInit();
		}).dimensions(lewo, y + 28, 260, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.literal(potwierdz ? "Kliknij, by usunąć" : "Usuń przedmiot"), b -> {
			if (potwierdz) {
				bot.usun(przedmiot);
				if (client != null) client.setScreen(new EkranPanel(bot));
			} else {
				potwierdz = true;
				clearAndInit();
			}
		}).dimensions(lewo, y + 60, 128, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.literal("Gotowe"), b -> close()).dimensions(lewo + 132, y + 60, 128, 20).build());
	}

	@Override
	public void render(DrawContext ctx, int mysX, int mysY, float delta) {
		super.render(ctx, mysX, mysY, delta);
		int y = height / 2 - 50;
		ctx.drawTextWithShadow(textRenderer, title, lewo, y - 30, 0xFF7CE38B);
		ctx.drawTextWithShadow(textRenderer, "Co wpisać po /ah search:", lewo, y - 13, 0xFFD0D0D0);
	}

	@Override
	public void close() {
		String t = wpisane.trim();
		if (!t.isEmpty()) przedmiot.szukaj = t;
		przedmiot.nastepnySkan = 0;
		bot.zapiszUstawienia();
		if (client != null) client.setScreen(new EkranPanel(bot));
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
