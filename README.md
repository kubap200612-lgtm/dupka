# RynekBot 0.1 (Minecraft 1.21.4, Fabric)

Obserwator rynku `/ah`. Zbiera dane do jednego pliku. **Ta wersja niczego nie kupuje ani nie wystawia.**

## Budowanie na GitHubie
1. Utwórz nowe, puste repozytorium.
2. Wrzuć do niego całą zawartość tego folderu, także folder `.github`.
3. Wejdź w zakładkę **Actions**, otwórz ostatni build i pobierz **RynekBot** z sekcji Artifacts.
4. Rozpakuj i wrzuć plik `.jar` do `mods` razem z Fabric API.

## Klawisze (można zmienić w ustawieniach sterowania)
- **B** - dodaj przedmiot pod kursorem (w oknie `/ah` lub w ekwipunku)
- **J** - panel
- **K** - start / stop

## Dane
Plik: `.minecraft/config/rynekbot/rynek-dane.txt` (w panelu jest przycisk otwierający folder).

| Linia | Znaczenie |
|---|---|
| `NOWA` | pojawiła się oferta |
| `ZNIKLA` | oferty nie było w dwóch pełnych skanach z rzędu; `typ` to WYGASLA, PONOWNIE_WYSTAWIONA albo KUPIONA_LUB_WYCOFANA |
| `SKAN` | pełny skan jednego przedmiotu |
| `SZYBKI` | skan najnowszych ofert całego rynku |
| `SPRZEDAZ` | wiadomość z czatu o Twojej sprzedaży |
| `SUROWE` | dokładny opis przykładowej oferty lub przycisku |
| `BLAD` | czego nie udało się odczytać |

Autor: CreatorS
