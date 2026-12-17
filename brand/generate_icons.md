# Icon set
`app/src/main/java/com/moneylens/app/ui/theme/MLIcons.kt` embeds Material Symbols Rounded (Apache 2.0, see MaterialSymbols-LICENSE.txt).
Source SVGs: https://github.com/google/material-design-icons/tree/master/symbols/web/<name>/materialsymbolsrounded/<name>_24px.svg
(`_fill1_24px.svg` for the filled navigation variants). Most use the 960-unit grid (viewBox 0 -960 960 960); a few
(auto_awesome, insights) are published in a 24-unit grid and use `icon24`. To add an icon: download the SVG, copy every
`d="…"` path into a new `val name by lazy { icon("name", "…") }` line, choosing icon/icon24 by the SVG's viewBox.
