package pl.creators.rynekbot.rdzen;

/** Wszystko, czego skaner potrzebuje od gry. Dzięki temu można go testować bez Minecrafta. */
public interface Gra {
	/** Czy jesteśmy na serwerze. */
	boolean polaczony();

	/** Czy jakiekolwiek okno jest otwarte (także czat i menu). */
	boolean cosOtwarte();

	/** Otwarte okno skrzyni/rynku albo null. */
	Widok widok();

	void komenda(String bezUkosnika);

	void kliknij(int syncId, int slot, int przycisk);

	void zamknij();

	String mojNick();
}
