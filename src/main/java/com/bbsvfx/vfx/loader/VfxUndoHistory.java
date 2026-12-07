package com.bbsvfx.vfx.loader;

import com.bbsvfx.vfx.model.VfxEffectDef;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Snapshot-based Undo/Redo history for the VFX Editor, with time-window coalescing so
 * continuous slider/trackpad/color drags collapse into clean single undo steps.
 */
public final class VfxUndoHistory
{
    public record Snapshot(String json, int emitterIndex) {}

    public record RestoreResult(VfxEffectDef def, int emitterIndex) {}

    private static final int MAX_ENTRIES = 64;
    private static final long COALESCE_NS = 450_000_000L;

    private final Deque<Snapshot> undoStack = new ArrayDeque<>();
    private final Deque<Snapshot> redoStack = new ArrayDeque<>();

    private String committedJson;
    private int committedEmitterIdx = 0;
    private boolean pendingBurst = false;
    private long lastEditNs = 0L;

    public void reset(VfxEffectDef def, int emitterIdx)
    {
        this.undoStack.clear();
        this.redoStack.clear();
        this.committedJson = def != null ? VfxJsonCodec.toJsonString(def) : null;
        this.committedEmitterIdx = emitterIdx;
        this.pendingBurst = false;
        this.lastEditNs = 0L;
    }

    /**
     * Call AFTER mutating {@code current} on continuous/widget edits (sliders, colors, toggles, drags).
     * Automatically pushes the pre-edit snapshot at the start of an edit burst and coalesces rapid updates.
     */
    public void recordEdit(VfxEffectDef current, int currentEmitterIdx, long nowNs)
    {
        if (current == null) return;
        if (!this.pendingBurst)
        {
            if (this.committedJson != null)
            {
                this.pushUndo(new Snapshot(this.committedJson, this.committedEmitterIdx));
            }
            this.redoStack.clear();
            this.pendingBurst = true;
        }
        this.lastEditNs = nowNs;
        this.committedEmitterIdx = currentEmitterIdx;
    }

    /**
     * Call BEFORE structural mutations (add/duplicate/delete emitter or burst) with the pre-mutation state,
     * OR pass pre-snapshot + commit new post state immediately.
     */
    public void pushBeforeStructuralChange(VfxEffectDef currentPreMutation, int emitterIdx, long nowNs)
    {
        if (currentPreMutation == null) return;
        this.flushPending(currentPreMutation, emitterIdx);
        String json = VfxJsonCodec.toJsonString(currentPreMutation);
        this.pushUndo(new Snapshot(json, emitterIdx));
        this.redoStack.clear();
        this.committedJson = json;
        this.committedEmitterIdx = emitterIdx;
        this.pendingBurst = false;
        this.lastEditNs = nowNs;
    }

    public void markStructuralCommitted(VfxEffectDef postMutation, int newEmitterIdx)
    {
        if (postMutation == null) return;
        this.committedJson = VfxJsonCodec.toJsonString(postMutation);
        this.committedEmitterIdx = newEmitterIdx;
        this.pendingBurst = false;
    }

    public void tick(VfxEffectDef current, int currentEmitterIdx, long nowNs)
    {
        if (this.pendingBurst && current != null && (nowNs - this.lastEditNs) >= COALESCE_NS)
        {
            this.committedJson = VfxJsonCodec.toJsonString(current);
            this.committedEmitterIdx = currentEmitterIdx;
            this.pendingBurst = false;
        }
    }

    public void flushPending(VfxEffectDef current, int currentEmitterIdx)
    {
        if (this.pendingBurst && current != null)
        {
            this.committedJson = VfxJsonCodec.toJsonString(current);
            this.committedEmitterIdx = currentEmitterIdx;
            this.pendingBurst = false;
        }
    }

    public boolean canUndo()
    {
        return !this.undoStack.isEmpty();
    }

    public boolean canRedo()
    {
        return !this.redoStack.isEmpty();
    }

    public int undoCount()
    {
        return this.undoStack.size();
    }

    public int redoCount()
    {
        return this.redoStack.size();
    }

    public RestoreResult undo(VfxEffectDef current, int currentEmitterIdx)
    {
        if (this.undoStack.isEmpty() || current == null)
        {
            return null;
        }
        String currentJson = VfxJsonCodec.toJsonString(current);
        this.redoStack.push(new Snapshot(currentJson, currentEmitterIdx));

        Snapshot prev = this.undoStack.pop();
        this.committedJson = prev.json();
        this.committedEmitterIdx = prev.emitterIndex();
        this.pendingBurst = false;

        VfxEffectDef restored = VfxJsonCodec.fromJsonString(prev.json());
        return restored == null ? null : new RestoreResult(restored, prev.emitterIndex());
    }

    public RestoreResult redo(VfxEffectDef current, int currentEmitterIdx)
    {
        if (this.redoStack.isEmpty() || current == null)
        {
            return null;
        }
        this.flushPending(current, currentEmitterIdx);
        String currentJson = VfxJsonCodec.toJsonString(current);
        this.pushUndo(new Snapshot(currentJson, currentEmitterIdx));

        Snapshot next = this.redoStack.pop();
        this.committedJson = next.json();
        this.committedEmitterIdx = next.emitterIndex();
        this.pendingBurst = false;

        VfxEffectDef restored = VfxJsonCodec.fromJsonString(next.json());
        return restored == null ? null : new RestoreResult(restored, next.emitterIndex());
    }

    private void pushUndo(Snapshot s)
    {
        while (this.undoStack.size() >= MAX_ENTRIES)
        {
            this.undoStack.removeLast();
        }
        this.undoStack.push(s);
    }
}
