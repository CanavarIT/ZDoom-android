// Android touch controls for ZDoom.
//
// Game:  left side  = floating analog stick (forward/strafe, run when pushed fully)
//        right side = drag to look
//        buttons    = ESC + console (top left), prev/next weapon + MAP (top right),
//                     USE + FIRE (bottom right); small ones are rounded rectangles, all drawn as icons.
//        FIRE finger can be dragged to look around while firing.
//        The soft keyboard pops up by itself whenever the game waits for text input.
// Menus: tap = click. A vertical swipe only moves the highlight (never clicks); a horizontal
//        drag behaves like a held mouse button (sliders).
// Layout: button positions/sizes can be edited in the launcher; they are stored in
//        <files>/touch_layout.txt and re-read whenever that file changes.

#ifdef __ANDROID__

#include <SDL.h>
#include <math.h>
#include <string.h>
#include <stdio.h>
#include <time.h>
#include <sys/stat.h>

#include "doomtype.h"
#include "doomdef.h"
#include "doomstat.h"
#include "gi.h"
#include "d_event.h"
#include "d_gui.h"
#include "c_cvars.h"
#include "c_dispatch.h"
#include "v_video.h"
#include "m_joy.h"
#include "c_console.h"
#include "menu/menu.h"
#include "i_touch.h"

extern bool GUICapture;
extern int chatmodeon;
extern constate_e ConsoleState;

CVAR(Float, touch_sensitivity, 2.4f, CVAR_ARCHIVE | CVAR_GLOBALCONFIG)
EXTERN_CVAR(Bool, freelook)

enum Mode { M_LEVEL, M_GUI, M_OTHER };
enum Role { R_NONE, R_STICK, R_LOOK, R_BTN, R_POINTER, R_TAP };
// B_INVL..B_FLYD: Heretic / Hexen extras (inventory, flight), shown only in those games.
// B_JUMP / B_CROUCH: "extra buttons", off by default (always on for jump in Hexen); the user
// switches them on in the launcher's controls editor.
enum { B_FIRE, B_USE, B_PREV, B_NEXT, B_MENU, B_MAP, B_CON, B_INVL, B_INVR, B_ITEM, B_FLYU, B_FLYD, B_JUMP, B_CROUCH, B_COUNT };

struct Button { const char *label; int key; const char *cmd; float cx, cy, r; bool down; bool rect; const char *up; };
static Button Btn[B_COUNT] = {
	{ "FIRE", KEY_LCTRL,  NULL,         0, 0, 0, false },
	{ "USE",  KEY_SPACE,  NULL,         0, 0, 0, false },
	{ "<",    0,          "weapprev",   0, 0, 0, false },
	{ ">",    0,          "weapnext",   0, 0, 0, false },
	{ "MENU", 0,          NULL,         0, 0, 0, false },
	{ "MAP",  0,          "togglemap",  0, 0, 0, false },
	{ "CON",  0,          "toggleconsole", 0, 0, 0, false },
	{ "INVL", 0,          "invprev",    0, 0, 0, false },
	{ "INVR", 0,          "invnext",    0, 0, 0, false },
	{ "ITEM", 0,          "invuse",     0, 0, 0, false },
	{ "FLYU", 0,          "+moveup",    0, 0, 0, false, false, "-moveup" },
	{ "FLYD", 0,          "+movedown",  0, 0, 0, false, false, "-movedown" },
	{ "JUMP", 0,          "+jump",      0, 0, 0, false, false, "-jump" },
	{ "CRCH", 0,          "crouch",     0, 0, 0, false },
};

struct Finger { bool used; SDL_FingerID id; int role; int btn; float sx, sy; int gmode; };
static Finger Fing[10];

static int   g_w = 1280, g_h = 720;
static int   g_mode = -1;
static bool  g_kb = false;
static float g_accx, g_accy;

// stick
static bool  g_stickOn;
static float g_sox, g_soy, g_scx, g_scy;	// origin / current (pixels)
static float g_sf, g_ss;					// resulting axes
static bool  g_shift;

static float Unit() { return g_h / 10.f; }

// ---- user layout, edited in the launcher: <files>/touch_layout.txt ------------------------
// One line per element:  NAME cx cy scale visible   (cx, cy = 0..1 of the screen size)
// NAME is FIRE USE PREV NEXT MENU MAP CON or STICK. Missing elements keep the defaults.
struct Ovr { bool has; float x, y, s; bool vis; };
static Ovr    g_ovr[B_COUNT + 1];		// [B_COUNT] = STICK
static bool   g_extra;				// "extra buttons" (jump, crouch) switched on in the editor
static time_t g_ovrTime = (time_t)-1;
static Uint32 g_ovrCheck;
static const char *const OvrNames[B_COUNT + 1] = { "FIRE", "USE", "PREV", "NEXT", "MENU", "MAP", "CON", "INVL", "INVR", "ITEM", "FLYU", "FLYD", "JUMP", "CROUCH", "STICK" };

static void LoadOverrides()
{
	Uint32 now = SDL_GetTicks();
	if (g_ovrTime != (time_t)-1 && now - g_ovrCheck < 1000) return;	// look for edits once a second
	g_ovrCheck = now;

	const char *home = getenv("HOME");
	if (home == NULL) return;
	char path[1024];
	snprintf(path, sizeof path, "%s/touch_layout.txt", home);
	struct stat st;
	time_t mt = (stat(path, &st) == 0) ? st.st_mtime : 0;
	if (mt == g_ovrTime) return;
	g_ovrTime = mt;
	memset(g_ovr, 0, sizeof g_ovr);
	g_extra = false;
	if (mt == 0) return;

	FILE *f = fopen(path, "r");
	if (f == NULL) return;
	char line[160];
	while (fgets(line, sizeof line, f))
	{
		if (strncmp(line, "EXTRA", 5) == 0) { int v = 0; if (sscanf(line + 5, "%d", &v) == 1) g_extra = v != 0; continue; }
		char name[16]; float x, y, sc; int vis;
		if (sscanf(line, "%15s %f %f %f %d", name, &x, &y, &sc, &vis) != 5) continue;
		for (int i = 0; i <= B_COUNT; i++)
		{
			if (strcmp(name, OvrNames[i]) != 0) continue;
			g_ovr[i].has = true;
			g_ovr[i].x = x < 0.f ? 0.f : (x > 1.f ? 1.f : x);
			g_ovr[i].y = y < 0.f ? 0.f : (y > 1.f ? 1.f : y);
			g_ovr[i].s = sc < 0.4f ? 0.4f : (sc > 2.5f ? 2.5f : sc);
			g_ovr[i].vis = vis != 0;
		}
	}
	fclose(f);
	SDL_Log("TOUCH custom layout loaded from %s", path);
}

static float StickScale() { return g_ovr[B_COUNT].has ? g_ovr[B_COUNT].s : 1.f; }
static float StickR() { return Unit() * 0.85f * StickScale(); }

// Layout modelled on classic Doom touch UIs:
//   top-left  : ESC (menu) + console        top-right : prev weapon, next weapon, MAP
//   bottom-right : USE (small) + FIRE (big), a little in from the corner
// Sizes are in "units" (1 unit = screen height / 10). Circles use r as radius; rounded
// rectangles (rect=true) are 1.4*r half-wide and r half-high.
static float RectHW(const Button &b) { return b.r * 1.4f; }

static void Layout()
{
	LoadOverrides();
	float u = Unit(), w = (float)g_w, h = (float)g_h;

	Btn[B_FIRE].cx = w - 1.15f*u; Btn[B_FIRE].cy = h - 1.10f*u; Btn[B_FIRE].r = 0.80f*u;
	Btn[B_USE ].cx = w - 2.75f*u; Btn[B_USE ].cy = h - 0.95f*u; Btn[B_USE ].r = 0.55f*u;

	float tr = 0.32f*u, ty = 0.62f*u;
	Btn[B_MENU].cx = 0.75f*u;     // ESC
	Btn[B_CON ].cx = 1.80f*u;     // console next to ESC
	Btn[B_MAP ].cx = w - 0.75f*u;
	Btn[B_NEXT].cx = w - 1.80f*u;
	Btn[B_PREV].cx = w - 2.85f*u;
	for (int i = B_PREV; i <= B_CON; i++) { Btn[i].cy = ty; Btn[i].r = tr; Btn[i].rect = true; }
	Btn[B_FIRE].rect = Btn[B_USE].rect = false;

	// Heretic / Hexen extras: one row in the top centre (offsets in units from the screen centre)
	static const float rx[B_FLYD - B_INVL + 1] = { -2.75f, -0.55f, -1.65f, 0.85f, 1.95f };	// INVL INVR ITEM FLYU FLYD
	for (int i = B_INVL; i <= B_FLYD; i++)
	{
		Btn[i].cx = w * 0.5f + rx[i - B_INVL] * u; Btn[i].cy = ty; Btn[i].r = tr; Btn[i].rect = true;
	}
	// jump / crouch: compact pair right above FIRE, within easy reach of the right thumb
	Btn[B_JUMP].cx   = w - 1.15f * u; Btn[B_JUMP].cy   = h - 2.55f * u;
	Btn[B_CROUCH].cx = w - 2.60f * u; Btn[B_CROUCH].cy = h - 2.55f * u;
	Btn[B_JUMP].r = Btn[B_CROUCH].r = tr; Btn[B_JUMP].rect = Btn[B_CROUCH].rect = true;

	// user customisation (position / size)
	for (int i = 0; i < B_COUNT; i++)
		if (g_ovr[i].has) { Btn[i].cx = g_ovr[i].x * w; Btn[i].cy = g_ovr[i].y * h; Btn[i].r *= g_ovr[i].s; }
}

static bool RavenGame() { return (gameinfo.gametype & GAME_Raven) != 0; }
static bool HexenGame() { return (gameinfo.gametype & GAME_Hexen) != 0; }

static bool Visible(int b)
{
	if (b >= B_INVL && b <= B_FLYD && !RavenGame()) return false;	// inventory / flight: Heretic and Hexen only
	if (b == B_JUMP && !(g_extra || HexenGame())) return false;		// jump: Hexen always, elsewhere only with extra buttons
	if (b == B_CROUCH && !g_extra) return false;
	if (b != B_MENU && g_ovr[b].has && !g_ovr[b].vis) return false;
	if (g_mode == M_LEVEL) return true;
	if (g_mode == M_GUI)   return b == B_MENU || b == B_CON;
	return b == B_MENU;
}

// ---------------------------------------------------------------- posting
static void PostKey(int key, bool down)
{
	event_t ev = { 0, 0, 0, 0, 0, 0, 0 };
	ev.type = down ? EV_KeyDown : EV_KeyUp;
	ev.data1 = key;
	D_PostEvent(&ev);
}

static void PostGUIKey(int key, bool down)
{
	event_t ev = { 0, 0, 0, 0, 0, 0, 0 };
	ev.type = EV_GUI_Event;
	ev.subtype = down ? EV_GUI_KeyDown : EV_GUI_KeyUp;
	ev.data1 = key;
	D_PostEvent(&ev);
}

static void PostGUIMouse(int px, int py, int sub)
{
	event_t ev = { 0, 0, 0, 0, 0, 0, 0 };
	ev.type = EV_GUI_Event;
	ev.subtype = sub;
	ev.data1 = px;
	ev.data2 = py;
	screen->ScaleCoordsFromWindow(ev.data1, ev.data2);
	D_PostEvent(&ev);
}

static void PostLook(int x, int y)
{
	event_t ev = { 0, 0, 0, 0, 0, 0, 0 };
	ev.type = EV_Mouse;
	ev.x = x;
	ev.y = y;
	D_PostEvent(&ev);
}

static void SetKeyboard(bool on)
{
	g_kb = on;
	if (on) SDL_StartTextInput(); else SDL_StopTextInput();
}

// True whenever the game is waiting for typed text: console, chat, or a text-entry menu
// (savegame name, player name, option-menu text fields). Everything funnels through these.
static bool WantsText()
{
	if (ConsoleState == c_down || ConsoleState == c_falling) return true;
	if (chatmodeon) return true;
	if (DMenu::CurrentMenu != NULL && DMenu::CurrentMenu->IsKindOf(RUNTIME_CLASS(DTextEnterMenu))) return true;
	return false;
}

static void UpdateKeyboard()
{
	bool want = WantsText();
	if (want != g_kb)
	{
		SDL_Log("TOUCH keyboard %s", want ? "show" : "hide");
		SetKeyboard(want);
	}
}

static void SetShift(bool on)
{
	if (on != g_shift) { g_shift = on; PostKey(KEY_LSHIFT, on); }
}

// ---------------------------------------------------------------- buttons
static void PressButton(int b, bool down)
{
	Button &bt = Btn[b];
	if (bt.down == down) return;
	bt.down = down;
	if (bt.key) { PostKey(bt.key, down); return; }
	if (!down) { if (bt.up) AddCommandString((char *)bt.up); if (b == B_MENU && g_mode == M_GUI) PostGUIKey(GK_ESCAPE, false); return; }
	if (b == B_MENU)
	{
		if (g_mode == M_GUI) PostGUIKey(GK_ESCAPE, true);
		else { PostKey(KEY_ESCAPE, true); PostKey(KEY_ESCAPE, false); }
	}
	else if (bt.cmd) AddCommandString((char *)bt.cmd);
}

static int HitButton(float px, float py)
{
	for (int i = 0; i < B_COUNT; i++)
	{
		if (!Visible(i)) continue;
		float dx = px - Btn[i].cx, dy = py - Btn[i].cy;
		if (Btn[i].rect)
		{
			float hw = RectHW(Btn[i]) + Unit() * 0.05f, hh = Btn[i].r + Unit() * 0.12f;
			if (fabsf(dx) <= hw && fabsf(dy) <= hh) return i;
		}
		else
		{
			float r = Btn[i].r * 1.1f;
			float minr = Unit() * 0.5f * (g_ovr[i].has && g_ovr[i].s < 1.f ? g_ovr[i].s : 1.f);
			if (r < minr) r = minr;	// keep small buttons easy to hit
			if (dx*dx + dy*dy <= r*r) return i;
		}
	}
	return -1;
}

// ---------------------------------------------------------------- state
static void ComputeStick()
{
	g_sf = g_ss = 0;
	if (!g_stickOn) { SetShift(false); return; }
	float dx = (g_scx - g_sox) / StickR(), dy = (g_scy - g_soy) / StickR();
	float m = sqrtf(dx*dx + dy*dy);
	if (m < 0.12f) { SetShift(false); return; }
	float s = (m > 1.f ? 1.f : m);
	s = (s - 0.12f) / 0.88f;
	dx = dx / m * s; dy = dy / m * s;
	g_sf = -dy;		// stick up -> forward (+)
	g_ss = -dx;		// stick right -> strafe right (game axis is inverted)
	SetShift(s > 0.92f);
}

void Touch_ReleaseAll()
{
	for (int i = 0; i < B_COUNT; i++) if (Btn[i].down) PressButton(i, false);
	for (int i = 0; i < 10; i++)
	{
		if (Fing[i].used && Fing[i].role == R_POINTER && Fing[i].gmode == 2) PostGUIMouse(0, 0, EV_GUI_LButtonUp);
		if (Fing[i].used && Fing[i].role == R_TAP) PostKey(KEY_SPACE, false);
		Fing[i].used = false;
	}
	g_stickOn = false; g_accx = g_accy = 0;
	ComputeStick();
}

static void UpdateMode()
{
	int m = GUICapture ? M_GUI : (gamestate == GS_LEVEL ? M_LEVEL : M_OTHER);
	if (m != g_mode)
	{
		if (g_mode != -1) Touch_ReleaseAll();
		g_mode = m;
		SDL_Log("TOUCH mode -> %s", m == M_LEVEL ? "LEVEL" : (m == M_GUI ? "GUI" : "OTHER"));
	}
	UpdateKeyboard();
}

static void ApplyLook(float ndx, float ndy)
{
	float k = 3000.f * touch_sensitivity;
	g_accx += ndx * k;
	g_accy += ndy * k * (float)g_h / (float)g_w;
	int ix = (int)g_accx, iy = (int)g_accy;
	g_accx -= ix; g_accy -= iy;
	if (!freelook) iy = 0;
	if (ix || iy) PostLook(ix, -iy);
}

// Menu pointer: a finger is NOT a held mouse button any more.
//   tap                -> click at the touch point
//   vertical swipe     -> only moves the highlight (nothing gets clicked on release)
//   horizontal drag    -> held mouse button from the start point (sliders)
static void PointerMove(Finger *f, float px, float py)
{
	float dx = px - f->sx, dy = py - f->sy, slop = Unit() * 0.35f;
	if (f->gmode == 0)
	{
		if (fabsf(dy) > slop && fabsf(dy) >= fabsf(dx)) f->gmode = 1;
		else if (fabsf(dx) > slop)
		{
			f->gmode = 2;
			PostGUIMouse((int)f->sx, (int)f->sy, EV_GUI_MouseMove);
			PostGUIMouse((int)f->sx, (int)f->sy, EV_GUI_LButtonDown);
		}
	}
	if (f->gmode != 0) PostGUIMouse((int)px, (int)py, EV_GUI_MouseMove);
}

static void PointerUp(Finger *f, float px, float py)
{
	if (f->gmode == 0)
	{
		PostGUIMouse((int)f->sx, (int)f->sy, EV_GUI_MouseMove);
		PostGUIMouse((int)f->sx, (int)f->sy, EV_GUI_LButtonDown);
		PostGUIMouse((int)f->sx, (int)f->sy, EV_GUI_LButtonUp);
	}
	else if (f->gmode == 2) PostGUIMouse((int)px, (int)py, EV_GUI_LButtonUp);
}

static Finger *FindFinger(SDL_FingerID id, bool create)
{
	for (int i = 0; i < 10; i++) if (Fing[i].used && Fing[i].id == id) return &Fing[i];
	if (!create) return NULL;
	for (int i = 0; i < 10; i++) if (!Fing[i].used) { Fing[i].used = true; Fing[i].id = id; Fing[i].role = R_NONE; Fing[i].btn = -1; Fing[i].gmode = 0; return &Fing[i]; }
	return NULL;
}

bool Touch_HandleEvent(const SDL_Event &e)
{
	if (e.type != SDL_FINGERDOWN && e.type != SDL_FINGERMOTION && e.type != SDL_FINGERUP)
		return false;

	UpdateMode();
	Layout();
	float px = e.tfinger.x * g_w, py = e.tfinger.y * g_h;

	if (e.type == SDL_FINGERDOWN)
	{
		Finger *f = FindFinger(e.tfinger.fingerId, true);
		if (!f) return true;
		int b = HitButton(px, py);
		SDL_Log("TOUCH down x=%.0f y=%.0f mode=%d hitBtn=%d(%s)", px, py, g_mode, b, b >= 0 ? Btn[b].label : "-");
		if (b >= 0) { f->role = R_BTN; f->btn = b; PressButton(b, true); }
		else if (WantsText())
		{
			// The game is waiting for text but the user may have dismissed the keyboard
			// (back gesture etc.): any tap outside the buttons brings it back.
			SDL_Log("TOUCH keyboard re-show on tap");
			g_kb = true;
			SDL_StartTextInput();
			f->role = R_POINTER; f->sx = px; f->sy = py; f->gmode = 0;
			PostGUIMouse((int)px, (int)py, EV_GUI_MouseMove);	// highlight only, no click yet
		}
		else if (g_mode == M_GUI)
		{
			f->role = R_POINTER; f->sx = px; f->sy = py; f->gmode = 0;
			PostGUIMouse((int)px, (int)py, EV_GUI_MouseMove);	// highlight only, no click yet
		}
		else if (g_mode == M_LEVEL)
		{
			if (e.tfinger.x < 0.45f && !g_stickOn)
			{
				SDL_Log("TOUCH role=STICK origin=%.0f,%.0f", px, py);
				f->role = R_STICK; g_stickOn = true;
				g_sox = g_scx = px; g_soy = g_scy = py;
				ComputeStick();
			}
			else { SDL_Log("TOUCH role=LOOK"); f->role = R_LOOK; }
		}
		else { f->role = R_TAP; PostKey(KEY_SPACE, true); }
		return true;
	}

	Finger *f = FindFinger(e.tfinger.fingerId, false);
	if (!f) return true;

	if (e.type == SDL_FINGERMOTION)
	{
		if (f->role == R_STICK) { g_scx = px; g_scy = py; ComputeStick(); }
		else if (f->role == R_POINTER) PointerMove(f, px, py);
		else if (f->role == R_LOOK || (f->role == R_BTN && f->btn == B_FIRE))
			ApplyLook(e.tfinger.dx, e.tfinger.dy);	// the FIRE finger can look around too
		return true;
	}

	// finger up
	SDL_Log("TOUCH up role=%d btn=%d", f->role, f->btn);
	if (f->role == R_BTN) PressButton(f->btn, false);
	else if (f->role == R_STICK) { g_stickOn = false; ComputeStick(); }
	else if (f->role == R_POINTER) PointerUp(f, px, py);
	else if (f->role == R_TAP) PostKey(KEY_SPACE, false);
	f->used = false;
	return true;
}

void Touch_AddAxes(float *axes)
{
	UpdateMode();
	if (g_mode != M_LEVEL) return;
	axes[JOYAXIS_Forward] += g_sf;
	axes[JOYAXIS_Side] += g_ss;
}

// ---------------------------------------------------------------- drawing
static void FillCircle(SDL_Renderer *r, float cx, float cy, float rad)
{
	int ir = (int)rad;
	for (int dy = -ir; dy <= ir; dy++)
	{
		float hw = sqrtf(rad*rad - (float)dy*dy);
		SDL_RenderDrawLine(r, (int)(cx - hw), (int)cy + dy, (int)(cx + hw), (int)cy + dy);
	}
}

static void RingCircle(SDL_Renderer *r, float cx, float cy, float rad)
{
	SDL_Point pts[65];
	for (int i = 0; i <= 64; i++)
	{
		float a = i * 6.2831853f / 64.f;
		pts[i].x = (int)(cx + cosf(a) * rad);
		pts[i].y = (int)(cy + sinf(a) * rad);
	}
	SDL_RenderDrawLines(r, pts, 65);
}

// Thick line / ring drawn as filled geometry (no double-blended pixels).
static void ThickLine(SDL_Renderer *r, float x0, float y0, float x1, float y1, float t)
{
	float dx = x1 - x0, dy = y1 - y0, l = sqrtf(dx*dx + dy*dy);
	if (l < 0.001f) return;
	float nx = -dy / l * t * 0.5f, ny = dx / l * t * 0.5f;
	Uint8 cr, cg, cb, ca;
	SDL_GetRenderDrawColor(r, &cr, &cg, &cb, &ca);
	SDL_Color c = { cr, cg, cb, ca };
	SDL_Vertex v[6] = {
		{ { x0 + nx, y0 + ny }, c, { 0, 0 } }, { { x0 - nx, y0 - ny }, c, { 0, 0 } }, { { x1 + nx, y1 + ny }, c, { 0, 0 } },
		{ { x1 + nx, y1 + ny }, c, { 0, 0 } }, { { x0 - nx, y0 - ny }, c, { 0, 0 } }, { { x1 - nx, y1 - ny }, c, { 0, 0 } },
	};
	SDL_RenderGeometry(r, NULL, v, 6, NULL, 0);
}

static void ThickRing(SDL_Renderer *r, float cx, float cy, float rad, float t)
{
	const int N = 40;
	Uint8 cr, cg, cb, ca;
	SDL_GetRenderDrawColor(r, &cr, &cg, &cb, &ca);
	SDL_Color c = { cr, cg, cb, ca };
	SDL_Vertex v[N * 6];
	float ri = rad - t * 0.5f, ro = rad + t * 0.5f;
	for (int i = 0; i < N; i++)
	{
		float a0 = i * 6.2831853f / N, a1 = (i + 1) * 6.2831853f / N;
		SDL_FPoint i0 = { cx + cosf(a0) * ri, cy + sinf(a0) * ri }, o0 = { cx + cosf(a0) * ro, cy + sinf(a0) * ro };
		SDL_FPoint i1 = { cx + cosf(a1) * ri, cy + sinf(a1) * ri }, o1 = { cx + cosf(a1) * ro, cy + sinf(a1) * ro };
		SDL_Vertex *q = &v[i * 6];
		q[0].position = i0; q[1].position = o0; q[2].position = o1;
		q[3].position = i0; q[4].position = o1; q[5].position = i1;
		for (int k = 0; k < 6; k++) { q[k].color = c; q[k].tex_coord.x = q[k].tex_coord.y = 0; }
	}
	SDL_RenderGeometry(r, NULL, v, N * 6, NULL, 0);
}

static void FillRoundRect(SDL_Renderer *r, float cx, float cy, float hw, float hh, float cr)
{
	for (int dy = (int)-hh; dy <= (int)hh; dy++)
	{
		float ady = fabsf((float)dy), inset = 0.f;
		if (ady > hh - cr) { float q = ady - (hh - cr); inset = cr - sqrtf(fmaxf(cr*cr - q*q, 0.f)); }
		SDL_RenderDrawLine(r, (int)(cx - hw + inset), (int)cy + dy, (int)(cx + hw - inset), (int)cy + dy);
	}
}

static void RoundRectOutline(SDL_Renderer *r, float cx, float cy, float hw, float hh, float cr, float t)
{
	const int S = 6;
	float px[4 * (S + 1)], py[4 * (S + 1)];
	static const float sx[4] = { 1, 1, -1, -1 }, sy[4] = { -1, 1, 1, -1 }, a0[4] = { -90, 0, 90, 180 };
	int n = 0;
	for (int c = 0; c < 4; c++)
		for (int i = 0; i <= S; i++)
		{
			float a = (a0[c] + 90.f * i / S) * 0.0174533f;
			px[n] = cx + sx[c] * (hw - cr) + cosf(a) * cr;
			py[n] = cy + sy[c] * (hh - cr) + sinf(a) * cr;
			n++;
		}
	for (int i = 0; i < n; i++) { int j = (i + 1) % n; ThickLine(r, px[i], py[i], px[j], py[j], t); }
}

// Icons instead of text. 'k' is the half-size of the glyph, 't' the stroke width.
static void DrawIcon(SDL_Renderer *r, int id, float cx, float cy, float rad)
{
	float k = rad * 0.52f;
	float t = rad * 0.13f; if (t < 2.f) t = 2.f;
	switch (id)
	{
	case B_FIRE:	// crosshair
		ThickRing(r, cx, cy, k * 0.62f, t);
		ThickLine(r, cx, cy - k * 0.85f, cx, cy - k * 1.3f, t);
		ThickLine(r, cx, cy + k * 0.85f, cx, cy + k * 1.3f, t);
		ThickLine(r, cx - k * 0.85f, cy, cx - k * 1.3f, cy, t);
		ThickLine(r, cx + k * 0.85f, cy, cx + k * 1.3f, cy, t);
		FillCircle(r, cx, cy, k * 0.2f);
		break;
	case B_USE:		// door with a knob
	{
		float l = cx - k * 0.6f, rr = cx + k * 0.6f, tp = cy - k * 1.05f, bt = cy + k * 1.05f;
		ThickLine(r, l, tp, rr, tp, t); ThickLine(r, rr, tp, rr, bt, t);
		ThickLine(r, rr, bt, l, bt, t); ThickLine(r, l, bt, l, tp, t);
		FillCircle(r, cx + k * 0.25f, cy + k * 0.1f, k * 0.17f);
		break;
	}
	case B_PREV:	// <
		ThickLine(r, cx + k * 0.35f, cy - k * 0.9f, cx - k * 0.35f, cy, t * 1.3f);
		ThickLine(r, cx - k * 0.35f, cy, cx + k * 0.35f, cy + k * 0.9f, t * 1.3f);
		break;
	case B_NEXT:	// >
		ThickLine(r, cx - k * 0.35f, cy - k * 0.9f, cx + k * 0.35f, cy, t * 1.3f);
		ThickLine(r, cx + k * 0.35f, cy, cx - k * 0.35f, cy + k * 0.9f, t * 1.3f);
		break;
	case B_MENU:	// three bars
		for (int i = -1; i <= 1; i++)
			ThickLine(r, cx - k * 0.85f, cy + i * k * 0.6f, cx + k * 0.85f, cy + i * k * 0.6f, t);
		break;
	case B_MAP:		// map pin
		ThickRing(r, cx, cy - k * 0.3f, k * 0.55f, t);
		ThickLine(r, cx - k * 0.5f, cy - k * 0.05f, cx, cy + k * 1.0f, t);
		ThickLine(r, cx + k * 0.5f, cy - k * 0.05f, cx, cy + k * 1.0f, t);
		FillCircle(r, cx, cy - k * 0.3f, k * 0.16f);
		break;
	case B_INVL:	// < [ ]
		ThickLine(r, cx - k * 0.25f, cy - k * 0.7f, cx - k * 0.8f, cy, t);
		ThickLine(r, cx - k * 0.8f, cy, cx - k * 0.25f, cy + k * 0.7f, t);
		ThickLine(r, cx + k * 0.15f, cy - k * 0.5f, cx + k * 0.95f, cy - k * 0.5f, t * 0.8f);
		ThickLine(r, cx + k * 0.95f, cy - k * 0.5f, cx + k * 0.95f, cy + k * 0.5f, t * 0.8f);
		ThickLine(r, cx + k * 0.95f, cy + k * 0.5f, cx + k * 0.15f, cy + k * 0.5f, t * 0.8f);
		ThickLine(r, cx + k * 0.15f, cy + k * 0.5f, cx + k * 0.15f, cy - k * 0.5f, t * 0.8f);
		break;
	case B_INVR:	// [ ] >
		ThickLine(r, cx + k * 0.25f, cy - k * 0.7f, cx + k * 0.8f, cy, t);
		ThickLine(r, cx + k * 0.8f, cy, cx + k * 0.25f, cy + k * 0.7f, t);
		ThickLine(r, cx - k * 0.15f, cy - k * 0.5f, cx - k * 0.95f, cy - k * 0.5f, t * 0.8f);
		ThickLine(r, cx - k * 0.95f, cy - k * 0.5f, cx - k * 0.95f, cy + k * 0.5f, t * 0.8f);
		ThickLine(r, cx - k * 0.95f, cy + k * 0.5f, cx - k * 0.15f, cy + k * 0.5f, t * 0.8f);
		ThickLine(r, cx - k * 0.15f, cy + k * 0.5f, cx - k * 0.15f, cy - k * 0.5f, t * 0.8f);
		break;
	case B_ITEM:	// slot with an artifact in it
		ThickLine(r, cx - k * 0.7f, cy - k * 0.7f, cx + k * 0.7f, cy - k * 0.7f, t);
		ThickLine(r, cx + k * 0.7f, cy - k * 0.7f, cx + k * 0.7f, cy + k * 0.7f, t);
		ThickLine(r, cx + k * 0.7f, cy + k * 0.7f, cx - k * 0.7f, cy + k * 0.7f, t);
		ThickLine(r, cx - k * 0.7f, cy + k * 0.7f, cx - k * 0.7f, cy - k * 0.7f, t);
		FillCircle(r, cx, cy, k * 0.3f);
		break;
	case B_JUMP:	// arrow up from a ground line
		ThickLine(r, cx, cy + k * 0.3f, cx, cy - k * 0.75f, t);
		ThickLine(r, cx - k * 0.45f, cy - k * 0.3f, cx, cy - k * 0.8f, t);
		ThickLine(r, cx + k * 0.45f, cy - k * 0.3f, cx, cy - k * 0.8f, t);
		ThickLine(r, cx - k * 0.65f, cy + k * 0.8f, cx + k * 0.65f, cy + k * 0.8f, t);
		break;
	case B_FLYU:	// double chevron up
		for (int j = 0; j < 2; j++)
		{
			float dy = (j == 0 ? -0.4f : 0.2f) * k;
			ThickLine(r, cx - k * 0.6f, cy + dy + k * 0.35f, cx, cy + dy - k * 0.15f, t * 1.2f);
			ThickLine(r, cx + k * 0.6f, cy + dy + k * 0.35f, cx, cy + dy - k * 0.15f, t * 1.2f);
		}
		break;
	case B_FLYD:	// double chevron down
		for (int j = 0; j < 2; j++)
		{
			float dy = (j == 0 ? -0.2f : 0.4f) * k;
			ThickLine(r, cx - k * 0.6f, cy + dy - k * 0.35f, cx, cy + dy + k * 0.15f, t * 1.2f);
			ThickLine(r, cx + k * 0.6f, cy + dy - k * 0.35f, cx, cy + dy + k * 0.15f, t * 1.2f);
		}
		break;
	case B_CROUCH:	// arrow down under a ceiling line
		ThickLine(r, cx, cy - k * 0.3f, cx, cy + k * 0.75f, t);
		ThickLine(r, cx - k * 0.45f, cy + k * 0.3f, cx, cy + k * 0.8f, t);
		ThickLine(r, cx + k * 0.45f, cy + k * 0.3f, cx, cy + k * 0.8f, t);
		ThickLine(r, cx - k * 0.65f, cy - k * 0.8f, cx + k * 0.65f, cy - k * 0.8f, t);
		break;
	case B_CON:		// >_
		ThickLine(r, cx - k * 0.8f, cy - k * 0.5f, cx - k * 0.2f, cy, t);
		ThickLine(r, cx - k * 0.2f, cy, cx - k * 0.8f, cy + k * 0.5f, t);
		ThickLine(r, cx + k * 0.1f, cy + k * 0.6f, cx + k * 0.9f, cy + k * 0.6f, t);
		break;
	}
}

void Touch_Draw(SDL_Renderer *r)
{
	SDL_GetRendererOutputSize(r, &g_w, &g_h);
	UpdateMode();
	Layout();
	static bool logged = false;
	if (!logged)
	{
		logged = true;
		SDL_Log("TOUCH icon layout v9: screen %dx%d unit=%.1f stickR=%.1f", g_w, g_h, Unit(), StickR());
		for (int i = 0; i < B_COUNT; i++)
			SDL_Log("TOUCH btn %-4s cx=%.0f cy=%.0f r=%.0f", Btn[i].label, Btn[i].cx, Btn[i].cy, Btn[i].r);
	}

	SDL_BlendMode old;
	Uint8 or_, og, ob, oa;
	SDL_GetRenderDrawBlendMode(r, &old);
	SDL_GetRenderDrawColor(r, &or_, &og, &ob, &oa);
	SDL_SetRenderDrawBlendMode(r, SDL_BLENDMODE_BLEND);

	for (int i = 0; i < B_COUNT; i++)
	{
		if (!Visible(i)) continue;
		const Button &b = Btn[i];
		SDL_SetRenderDrawColor(r, 255, 255, 255, b.down ? 90 : 20);
		if (b.rect) FillRoundRect(r, b.cx, b.cy, RectHW(b), b.r, b.r * 0.5f);
		else FillCircle(r, b.cx, b.cy, b.r);
		SDL_SetRenderDrawColor(r, 255, 255, 255, b.down ? 190 : 120);
		float st = Unit() * 0.02f; if (st < 2.f) st = 2.f;
		if (b.rect) RoundRectOutline(r, b.cx, b.cy, RectHW(b), b.r, b.r * 0.5f, st);
		else ThickRing(r, b.cx, b.cy, b.r, st);
		SDL_SetRenderDrawColor(r, 255, 255, 255, b.down ? 255 : 200);
		DrawIcon(r, i, b.cx, b.cy, b.rect ? b.r * 1.2f : b.r);
	}

	if (g_mode == M_LEVEL)
	{
		float R = StickR();
		float ox = g_stickOn ? g_sox : (g_ovr[B_COUNT].has ? g_ovr[B_COUNT].x * g_w : Unit() * 1.9f);
		float oy = g_stickOn ? g_soy : (g_ovr[B_COUNT].has ? g_ovr[B_COUNT].y * g_h : g_h - Unit() * 1.5f);
		SDL_SetRenderDrawColor(r, 255, 255, 255, g_stickOn ? 30 : 18);
		FillCircle(r, ox, oy, R);
		SDL_SetRenderDrawColor(r, 255, 255, 255, 90);
		RingCircle(r, ox, oy, R);
		float kx = ox, ky = oy;
		if (g_stickOn)
		{
			float dx = g_scx - g_sox, dy = g_scy - g_soy, m = sqrtf(dx*dx + dy*dy);
			if (m > R) { dx *= R / m; dy *= R / m; }
			kx += dx; ky += dy;
		}
		SDL_SetRenderDrawColor(r, 255, 255, 255, g_stickOn ? 140 : 70);
		FillCircle(r, kx, ky, R * 0.38f);
	}

	SDL_SetRenderDrawColor(r, or_, og, ob, oa);
	SDL_SetRenderDrawBlendMode(r, old);
}

#endif	// __ANDROID__
