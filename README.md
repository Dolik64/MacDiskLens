# MacDiskLens

MacDiskLens je grafický analyzátor zaplnění disku pro macOS. Používá systémovou
utilitu `du`, zobrazuje velikosti ve stromu, tabulce a interaktivní treemapě a
zvlášť vypisuje všechna místa, která macOS odmítl zpřístupnit.

Projekt je ve verzi **0.1.0** a je záměrně pouze pro čtení. Nic nemaže.

## Co první verze umí

- sken zvolené složky přes `/usr/bin/du`;
- výchozí sken skutečného datového svazku `/System/Volumes/Data`;
- volitelnou hloubku zobrazení 1–6;
- administrátorský scan přes standardní dialog macOS;
- strom složek, tabulku a plošnou treemap vizualizaci;
- seznam největších jednotlivých souborů (od 10 MB, nejvýše 500) z celé skenované
  složky bez ohledu na hloubku, s datem změny a ukázáním ve Finderu;
- zanoření dvojklikem a otevření položky ve Finderu;
- seznam `Permission denied`, `Operation not permitted` a ostatních chyb;
- přehled lokálních Time Machine a APFS snapshotů;
- porovnání nalezených dat s údajem svazku z `diskutil`;
- export výsledku, chyb a největších souborů do CSV.

## Proč aplikace může stále ukázat nepřístupná data

Full Disk Access a administrátorský účet nejsou totéž co vypnutí zabezpečení
macOS. SIP a Data Vault chrání některé databáze i před uživatelem `root`.
MacDiskLens tyto chyby neskrývá. Ukáže je v samostatné záložce a celý výsledek
označí jako neúplný.

Položka **Rozdíl (orientační)** může zahrnovat:

- APFS a Time Machine snapshoty;
- metadata a režii souborového systému;
- sdílené bloky, klony a hardlinky;
- data na dalších APFS svazcích;
- nepřístupné složky.

Proto nejde automaticky o prostor, který je bezpečné smazat.

## Spuštění v IntelliJ IDEA

1. Otevři v IntelliJ složku `MacDiskLens` jako projekt.
2. Pokud IntelliJ nenajde JDK, otevři **File → Project Structure → SDK** a
   stáhni JDK 17 nebo novější.
3. Otevři třídu
   `src/main/java/cz/jirkadolezal/macdisklens/App.java`.
4. Klikni na zelenou šipku u metody `main`.

Při vývoji běží aplikace uvnitř IntelliJ. V nastavení macOS proto povol
**Full Disk Access aplikaci IntelliJ IDEA**, poté IntelliJ úplně ukonči a znovu
spusť.

## Spuštění bez IntelliJ

Pokud máš nainstalované plné JDK 17+, dvakrát klikni na:

```text
run-macos.command
```

Když macOS soubor odmítne spustit, klikni na něj pravým tlačítkem a zvol
**Otevřít**.

## Rychlý test projektu

V IntelliJ spusť třídu:

```text
src/test/java/cz/jirkadolezal/macdisklens/SmokeTest.java
```

Test vytvoří dočasné složky, proskenuje je a ověří export CSV. Po dokončení je
automaticky odstraní.

## Vytvoření Mac aplikace

Dvakrát klikni na:

```text
package-macos.command
```

Výsledkem bude:

```text
dist/MacDiskLens.app
```

Tato lokálně vytvořená aplikace není podepsaná ani notarizovaná. Je určena pro
vlastní použití. Po prvním spuštění jí povol Full Disk Access a restartuj ji.

## Doporučený způsob používání

1. Začni cestou `/System/Volumes/Data`, hloubkou 2 a běžným režimem.
2. Podívej se na treemap a tabulku.
3. Dvojklikem proskenuj podezřele velkou složku podrobněji.
4. Administrátorský režim zapni pouze v případě výrazného rozdílu nebo velkého
   počtu chyb oprávnění.
5. Před ručním smazáním neznámé systémové položky vždy zjisti, k čemu slouží.

## Další plánované kroky

- podepsaný nativní privilegovaný helper místo AppleScriptu;
- bezpečné kategorie známých cache a vývojářských dat;
- historie scanů a porovnání změn;
- přesnější interpretace fyzických bloků APFS;
- podepsaný DMG instalátor a vlastní ikona.
