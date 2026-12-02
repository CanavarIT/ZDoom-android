// Android touch controls (on-screen stick, look area and buttons).
#ifndef I_TOUCH_H
#define I_TOUCH_H
#ifdef __ANDROID__
#include <SDL.h>

bool Touch_HandleEvent(const SDL_Event &ev);	// true if the event was consumed
void Touch_Draw(SDL_Renderer *r);			// draw overlay on top of the frame
void Touch_AddAxes(float *axes);			// analog move axes (JOYAXIS_*)
void Touch_ReleaseAll();
#endif
#endif
