# engine-ui

2D widget tree and UI models. 2D-safe. Optional module.
Coordinates: `com.github.SOS-Games.jvm-engine:engine-ui:0.1.0`.
Package: `io.github.sosgames.engine.ui`.

Depends on engine-core and engine-console only. It must
never depend on engine-gl, engine-3d, engine-physics,
engine-ecs, or engine-lua. A game supplies textures,
fonts, skins, and saved rects through injected hooks.
engine-ui never loads game data files.

## Two layers

- Model classes: plain logic, no libGDX types. This is
  where the module starts.
- Widget classes: libGDX Scene2D is allowed here, per
  [architecture.md](architecture.md). Generic constructors
  still must not own a Texture, because texture creation
  needs a GL context. Textures arrive injected or build
  lazily on first draw.

## Commands

UiConsoleModule registers two commands. Both read UiProbe,
which the game binds at startup with its stack and rect
store. Unbound reports bound=false, so the headless CLI
works with no window. Success and failure use the standard
envelope; extra arguments are ignored.

- `ui.screens`: `{bound, count, screens:[{name, visible,
  pinned, modal}]}` in stack order, modal bottom-to-top
  then retained pinned screens. Visible means the screen
  root is shown. Modal means the screen sits in the modal
  stack, not the retained set.
- `ui.layout <screen>`: `{bound, screen, rect:{x,y,w,h}
  stage pixels, fractions:{x,y,w,h} with y from the top,
  stage:{w,h}, tracked}`. Tracked means the bound rect
  store has a saved rect for the name. Missing argument is
  a usage error. Unknown screen (when bound) is an error.
  With no stage yet, rect falls back to local bounds and
  fractions and stage are null.

## Classes today

Pure models moved from jvm-mw in the engine split slice 1
(jvm-mw phase 86):

- AspectFit: letterbox fit math for fullscreen images.
- ConsoleText: console completion and history find.
- ControllerButtons: controller button label table.
- ControllerFocus: controller focus index math.
- CursorSpec: cursor.xml parsing. Resource names stay
  strings; loading textures is the game's job.
- MessageQueue: timed and persistent message queue model.
- PinState: pin button state for pinnable windows.
- ScreenFaderModel: fullscreen fade timing model.
- TextColours: colour parsing from caller-supplied tags.

All nine are free of libGDX and game types. Their unit
tests run headless in this module.

Moved in slice 2 (jvm-mw phase 87):

- UiScale: GUI scale and tracked-window fraction math.
  Takes the engine-core `WindowRect` DTO. No libGDX.
- KeyboardNavigation: keyboard focus engine in full. Pure
  rect-list core (Direction, RectEntry, switchFocus) plus
  the Scene2D actor layer, merged back in slice 3.

Moved in slice 3 (jvm-mw phase 88). Scene2D widgets. Art
arrives injected as drawables, regions, or skins. Generic
constructors own no Texture: DynamicStatBar and
BackgroundImage build their one-pixel textures lazily on
first draw or first backdrop show.

- Divider, TiledDrawable, StripDrawable: strip drawables.
- FrameDrawable: nine-piece window frame.
- ClippedGroup: scissor-clipped group.
- DynamicStatBar: titled progress bar.
- ScreenFader: fade overlay over ScreenFaderModel.
- MessageBoxLayer: MessageQueue view.
- StatRow: labelled stat row.
- TitlePlate: caption plate.
- BackgroundImage: aspect-fit fullscreen image.
- GeometryBatch: layout-recording batch for screenshot
  debug modes. Its scissor query stays null-guarded.

The mock-GL test harness (UiTestSupport) lives in this
module's test fixtures, so games' headless tests can use
it through Gradle test-fixtures variants. Exemptions for
game overlay actors are by class simple name.

Moved in slice 4 (jvm-mw phase 89): the window framework.
Batch-next slice markers in the code are history notes;
the behavior they describe is implemented and tested.

- UiScreen: one named screen on the stack.
- UiStack: modal stack with pinned retained layer and
  top layer, focus save and restore.
- UiWindow: tracked-window frame recipe (renamed from
  the game's MwWindow on the move). Pack-to-fit sizing,
  caption row, position clamp.
- WindowChrome: title-bar drag with clamping. Fractions
  convert to the engine-core WindowRect DTO. Persistence
  goes through RectStore, keyed by screen name.
- WindowMaximizeGesture: shift-double-click maximize and
  plain-double-click toggle gestures.
- ConfirmationScreen, MessageDialog, TextInputDialog,
  CountDialog: generic modal dialogs over UiScreen and
  MessageQueue. Modal ownership is UiStack's, decided
  here: these dialogs are ordinary modal screens.
