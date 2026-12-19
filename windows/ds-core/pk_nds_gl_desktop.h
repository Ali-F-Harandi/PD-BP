#pragma once
// The desktop core's GPU renderer (pk_nds_gl_desktop.cpp; pk_nds_gl_stub.cpp where a build has none).

// Our GL context stays current on the emulation thread from one GL call to the next. A frontend may draw with GL on that
// same thread (SDL's renderer), so every entry point of the core ends with this: whatever was current before is again.
void pk_nds_gl_release();
