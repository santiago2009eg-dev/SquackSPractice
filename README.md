# SquackSPractice 1.0.0
Plugin de Practice PvP para Paper 1.21.4+ (Java 21). Los bots necesitan el plugin Citizens en el servidor.
Se compila con GitHub Actions (workflow .github/workflows/build.yml). El .jar aparece en Actions > Artifacts.
Comandos: /practice help

## Bots (v1.1)
Los bots usan la entidad Mannequin de Paper (1.21.9+): modelo de jugador con skin, vida y knockback reales, sin Citizens.
En servidores anteriores se usa Citizens si esta instalado y, si no, un cuerpo de mob (Husk) que funciona en cualquier version. Opcion `bots.provider` en config.yml (auto | mannequin | citizens).
Compilar requiere la API de Paper 1.21.10 (ya configurada en build.gradle.kts).

## Novedades v1.2
- Bots con skins de los personajes de Minecraft (Steve, Alex, Ari, Efe, Kai, Makena, Noor, Sunny, Zuri) o de una cuenta real (bots.yml).
- Los bots usan lo que tengan en su kit: tótems (los reponen), enderpearls, telarañas, manzanas, pociones de curación y de mejora,
  y en Crystal PvP obsidiana + cristales del End (los colocan y los explotan).
- En combate se ignora la protección de otros plugins (WorldGuard...): bloques, telarañas, cristales, explosiones, PvP y perlas.
  Se puede apagar con match.override-protection: false.
- Al terminar la partida la arena se regenera sola: bloques puestos o destruidos, explosiones, telarañas, agua/lava, cristales y objetos sueltos.
