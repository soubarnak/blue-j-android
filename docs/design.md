# UI Design Contract

Status: active

<!-- pending: template value until a prototype is approved. active: set by bong-prototype when it locks the approved prototype here. none: set by setup-bong-skills for a project with no GUI. -->

## Design inputs

- Project has a user interface.
- Design will be optimized for mobile screens and Android tablets.
- Should have the same UI colours and structure as BlueJ, customized for the mobile viewport.
- Prototype reviewed: `prototypes/bluej-android-ui/index.html` (viewport meta `width=device-width, initial-scale=1.0`).

## Approved Prototype

- **Path:** `prototypes/bluej-android-ui/index.html`
- **Decision:** Approved explicitly by user on `2026-12-18` ("Approved").

## Design Tokens

Exact colour tokens extracted from upstream BlueJ (`BlueJ-Greenfoot/bluej/lib/stylesheets/pkgmgrframe.css`, `java-colors.css`, `terminal.css`, `ClassTarget.java`, `ObjectBackground.java`):

### Surfaces & Chrome
- Window / Chrome background: `#E5E5E5` (`rgb(229, 229, 229)`)
- Class Diagram canvas: `#F9F7F2` (`rgb(249, 247, 242)`)
- Object Bench surface: `#EFEDE8` (`rgb(239, 237, 232)`)
- Pane border: `#808080` (`gray`), `5dp` corner radius (`1dp` border width)
- Terminal surface: `#FBFBFB` (`rgb(251, 251, 251)`)

### Class Diagram Cards & Object Bench
- Java Class card: `#EFCC95` (`rgb(239, 204, 149)`), hover `#F5DEC0`, `1dp` `#000000` border (`3dp` when selected)
- Unit Test card: `#A6BF89` (`rgb(166, 191, 137)`)
- Package card: `#BD85AA` (`rgb(189, 133, 170)`)
- README / Text file card: `#C5CDCE` (`rgb(197, 205, 206)`)
- Uncompiled diagonal stripes: `#9E8B74` (`rgb(158, 139, 116)`)
- Compile-error diagonal stripes: `#AA503C` (`rgb(170, 80, 60)`)
- Object Bench instance pill: `#E34747` (`rgb(227, 71, 71)`), `1.5dp` `#000000` border, `10dp` radius, drop shadow, `#FFFFFF` centered text (`name:\nClassName`)

### Java Editor Scopes & Syntax Tokens
- Editor background: `#FFFFFF`
- Class scope: `#E1F8E1` (border `#BCDABC`)
- Method scope: `#FAFAB4` (border `#D7D7CD`)
- Selection / `if` scope: `#E9E9F8` (border `#BCBCD2`)
- Loop scope: `#F8E9F8` (border `#D2B1D2`)
- Syntax tokens: `keyword1` `#660033`, `keyword2` / `primitive` `#CC0000`, `keyword3` `#006699`, `string-literal` `#006600`, `javadoc` `#000099`, `comment` `#999999`, `invalid` `#FF3300`, `caret` `#FF0064`

### Terminal & VM Indicators
- Terminal stdout: `#000000`, stdin echo: `#0000FF`, method call record: `#A52A2A`, stderr: `#FF0000`, clickable stack-trace link: `#FF6060`
- VM activity bar: active `#000080` (`navy`), track border `#BEBEBE`
- Reset VM icon: `#8C8C8C`
- STOP octagon button: `#8B0000` (`darkred`) with `#FFFFFF` label

### Typography & Spacing
- Chrome / UI font: Android sans-serif (Roboto) — `14sp` titles, `13sp` buttons/headers, `12sp` labels/status, `10sp` stereotypes/badges
- Code / Terminal font: Monospace (`12sp`–`14sp`, line-height `1.55`)
- Spacing & radii: `5dp` pane/card corner radius, `10dp` Object Bench pill radius, `6dp` workspace padding/gaps, `>= 48dp` minimum touch targets on mobile navigation and primary actions

## Components & Layout Patterns

- **Phone (`< 600dp` width, `390×844` baseline):**
  - Top App Bar (`#E5E5E5`): Project menu button, `+ Class`, `Compile`, compact VM activity bar + Reset VM button.
  - Single active pane: `Diagram` (pannable Class Diagram + collapsible Object Bench bottom tray), `Editor` (file tabs + scope-coloured Java editor + Java Quick-Symbol Bar `{ } ( ) ; . " = Tab Undo`), `Terminal` (Clear + STOP + log + stdin input), or `Projects` (`package.bluej` list + SAF `.zip` import/export).
  - Persistent 4-tab Bottom Navigation (`Diagram`, `Editor`, `Terminal`, `Projects`).
- **Android Tablet (`>= 600dp` width, `1024×680` baseline):**
  - Mirrors desktop BlueJ: left tool rail (`New Class...`, `Compile`, `Reset VM`, view switchers `Editor` / `Terminal` / `Projects`), central Class Diagram (`#F9F7F2`), docked right split pane (`Editor` / `Terminal` / `Projects`), persistent bottom Object Bench (`#EFEDE8`), and bottom status bar.
- **Interactive Sheets / Dialogs:**
  - Class Action Sheet (`new ClassName(...)`, `void main(String[] args)`, `Open Editor`, `Compile`).
  - Constructor Parameter Dialog (instance name + parameters + live validation).
  - Object Bench Method Sheet + Method Result Dialog.
  - New Class Dialog (`Class` / `Interface` / `Unit Test` + Java identifier validation).
  - Projects view (`package.bluej` metadata badge + SAF `.zip` import/export).

## Required Interactive States

- **Normal:** Compiled cards, active Object Bench, clean status bar.
- **Empty Project:** "No classes in this project" overlay with `+ Create First Class` CTA; empty Object Bench hint.
- **Compiling (Loading):** Animated `#000080` VM activity bar, uncompiled stripes, status `"Compiling with ECJ & D8..."`.
- **Compile Error:** `#AA503C` diagonal stripes + `1 error` badge on class card, inline red error bar in Editor with line highlight and quick fix/recompile action.
- **Runtime Error:** `#FF0000` exception message + clickable `#FF6060` stack-trace link in Terminal jumping to Editor file/line; STOP `#8B0000` button terminates/resets `:runner` VM.
- **Validation Error:** Inline `#8B0000` error text on invalid Java class/instance identifier or invalid numeric parameter.

## Responsive Breakpoints & Accessibility

- **Breakpoints:** Compact Phone `< 600dp` (`390×844` reference), Medium/Expanded Android Tablet `>= 600dp` (`1024×680` reference).
- **Accessibility Target:** WCAG 2.2 AA contrast, `>= 48dp` touch targets on mobile controls, content descriptions / semantic labels on all icon buttons and diagram cards, visible focus rings (`#005FCC`) for hardware keyboard navigation on Android tablets.
