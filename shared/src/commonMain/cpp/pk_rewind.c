/* Adapted from mGBA's src/core/rewind.c, Copyright (c) 2013-2016 Jeffrey Pfau.
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 *
 * REWIND for the player's core: mGBA's own ring of state diffs (struct
 * mCoreRewindContext, its PatchFast entries), but the states are taken and put
 * back WITHOUT the save data. mCoreRewindAppend / Restore pass
 * SAVESTATE_SAVEDATA, and loading a state with it writes the state's copy of the
 * save over the save file - every rewound frame would rewrite it. Here the save
 * file only ever changes when the game itself saves (CLAUDE.md: save files are
 * sacred). The states are taken and put back on the emu thread; the diff between
 * the last two runs on one worker thread (pk_rewind_append hands it over, every
 * other call waits for it first), with a third buffer to take the next state into
 * meanwhile. Only the first context made gets the worker; others diff inline.
 */
#include "pk_rewind.h"

#include <pthread.h>

#include <mgba/core/core.h>
#include <mgba/core/serialize.h>
#include <mgba-util/patch/fast.h>
#include <mgba-util/vfs.h>

// libmgba is built with threading, so its mCoreRewindContext carries the thread
// fields; built without them here, mCoreRewindContextInit / Deinit would write past
// ours (REWIND OFF once froze the game and corrupted the core lock next to it).
#ifdef DISABLE_THREADING
#error "pk_rewind.c must see mGBA's threaded mCoreRewindContext: define USE_PTHREADS (CMakeLists.txt)"
#endif

#define PK_REWIND_FLAGS SAVESTATE_RTC

static void pk_rewindDiff(struct mCoreRewindContext* context) {
	++context->current;
	if (context->size < mCoreRewindPatchesSize(&context->patchMemory)) {
		++context->size;
	}
	if (context->current >= mCoreRewindPatchesSize(&context->patchMemory)) {
		context->current = 0;
	}
	struct PatchFast* patch = mCoreRewindPatchesGetPointer(&context->patchMemory, context->current);
	size_t size2 = context->currentState->size(context->currentState);
	size_t size = context->previousState->size(context->previousState);
	if (size2 > size) {
		context->previousState->truncate(context->previousState, size2);
		size = size2;
	} else if (size > size2) {
		context->currentState->truncate(context->currentState, size);
	}
	void* current = context->previousState->map(context->previousState, size, MAP_READ);
	void* next = context->currentState->map(context->currentState, size, MAP_READ);
	diffPatchFast(patch, current, next, size);
	context->previousState->unmap(context->previousState, current, size);
	context->currentState->unmap(context->currentState, next, size);
}

struct pk_rewind_worker {
	pthread_mutex_t mu;
	pthread_cond_t workCv;
	pthread_cond_t doneCv;
	pthread_t thread;
	struct mCoreRewindContext* ctx;
	struct VFile* stagingState;
	bool started;
	bool stop;
	bool diffBusy;
};

static struct pk_rewind_worker sRewindWorker;

static void* pk_rewindWorkerLoop(void* arg) {
	struct pk_rewind_worker* w = (struct pk_rewind_worker*) arg;
	for (;;) {
		pthread_mutex_lock(&w->mu);
		while (!w->stop && !w->diffBusy) {
			pthread_cond_wait(&w->workCv, &w->mu);
		}
		if (w->stop && !w->diffBusy) {
			pthread_mutex_unlock(&w->mu);
			return NULL;
		}
		struct mCoreRewindContext* ctx = w->ctx;
		pthread_mutex_unlock(&w->mu);

		pk_rewindDiff(ctx);

		pthread_mutex_lock(&w->mu);
		w->diffBusy = false;
		pthread_cond_broadcast(&w->doneCv);
		pthread_mutex_unlock(&w->mu);
	}
}

static void pk_rewindSync(struct mCoreRewindContext* context) {
	struct pk_rewind_worker* w = &sRewindWorker;
	if (!w->started || w->ctx != context) {
		return;
	}
	pthread_mutex_lock(&w->mu);
	while (w->diffBusy) {
		pthread_cond_wait(&w->doneCv, &w->mu);
	}
	pthread_mutex_unlock(&w->mu);
}

void pk_rewind_init(struct mCoreRewindContext* context, size_t entries) {
	mCoreRewindContextInit(context, entries, false);
	context->current = 0;

	struct pk_rewind_worker* w = &sRewindWorker;
	if (!w->started) {
		w->stagingState = VFileMemChunk(NULL, 0);
		if (w->stagingState) {
			pthread_mutex_init(&w->mu, NULL);
			pthread_cond_init(&w->workCv, NULL);
			pthread_cond_init(&w->doneCv, NULL);
			w->ctx = context;
			w->stop = false;
			w->diffBusy = false;
			if (pthread_create(&w->thread, NULL, pk_rewindWorkerLoop, w) == 0) {
				w->started = true;
			} else {
				pthread_cond_destroy(&w->doneCv);
				pthread_cond_destroy(&w->workCv);
				pthread_mutex_destroy(&w->mu);
				w->stagingState->close(w->stagingState);
				w->stagingState = NULL;
				w->ctx = NULL;
			}
		}
	}
}

void pk_rewind_deinit(struct mCoreRewindContext* context) {
	struct pk_rewind_worker* w = &sRewindWorker;
	if (w->started && w->ctx == context) {
		pthread_mutex_lock(&w->mu);
		while (w->diffBusy) {
			pthread_cond_wait(&w->doneCv, &w->mu);
		}
		w->stop = true;
		pthread_cond_signal(&w->workCv);
		pthread_mutex_unlock(&w->mu);
		pthread_join(w->thread, NULL);
		pthread_cond_destroy(&w->doneCv);
		pthread_cond_destroy(&w->workCv);
		pthread_mutex_destroy(&w->mu);
		w->started = false;
		w->ctx = NULL;
		// The staging buffer is the owner's: another context's deinit must leave it alone (the owner may be
		// serializing into it right now).
		if (w->stagingState) {
			w->stagingState->close(w->stagingState);
			w->stagingState = NULL;
		}
	}
	mCoreRewindContextDeinit(context);
}

void pk_rewind_append(struct mCoreRewindContext* context, struct mCore* core) {
	if (!context->currentState) {
		return;
	}
	struct pk_rewind_worker* w = &sRewindWorker;
	if (w->started && w->stagingState && w->ctx == context) {
		// Serialize into the staging buffer while any previous diff finishes on the worker thread.
		mCoreSaveStateNamed(core, w->stagingState, PK_REWIND_FLAGS);
		pthread_mutex_lock(&w->mu);
		while (w->diffBusy) {
			pthread_cond_wait(&w->doneCv, &w->mu);
		}
		struct VFile* oldPrev = context->previousState;
		context->previousState = context->currentState;
		context->currentState = w->stagingState;
		w->stagingState = oldPrev;
		w->diffBusy = true;
		pthread_cond_signal(&w->workCv);
		pthread_mutex_unlock(&w->mu);
		return;
	}
	struct VFile* nextState = context->previousState;
	mCoreSaveStateNamed(core, nextState, PK_REWIND_FLAGS);
	context->previousState = context->currentState;
	context->currentState = nextState;
	pk_rewindDiff(context);
}

bool pk_rewind_restore(struct mCoreRewindContext* context, struct mCore* core) {
	pk_rewindSync(context);
	if (!context->currentState || !context->size) {
		return false;
	}
	--context->size;

	mCoreLoadStateNamed(core, context->previousState, PK_REWIND_FLAGS);
	if (context->current == 0) {
		context->current = mCoreRewindPatchesSize(&context->patchMemory);
	}
	--context->current;

	if (context->size) {
		struct PatchFast* patch = mCoreRewindPatchesGetPointer(&context->patchMemory, context->current);
		size_t size2 = context->previousState->size(context->previousState);
		size_t size = context->currentState->size(context->currentState);
		if (size2 < size) {
			size = size2;
		}
		void* current = context->currentState->map(context->currentState, size, MAP_READ);
		void* previous = context->previousState->map(context->previousState, size, MAP_WRITE);
		patch->d.applyPatch(&patch->d, previous, size, current, size);
		context->currentState->unmap(context->currentState, current, size);
		context->previousState->unmap(context->previousState, previous, size);
	}
	struct VFile* nextState = context->previousState;
	context->previousState = context->currentState;
	context->currentState = nextState;
	return true;
}
