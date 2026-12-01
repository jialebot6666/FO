package com.door.hunt.utils.algorithms;

import com.door.hunt.utils.IndexEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * 状态机 (从 SlimefunHelper-1.21.1 移植)。
 */
public class StateMachine {
    int state;
    final int initState;
    boolean currentEnd = false;
    final StateAction[] actions;
    final StateUpdater updater;
    final List<IndexEntry<StateUpdateListener>> listeners = new ArrayList<>();

    public StateMachine(int initializeState, StateUpdater stateUpdater, StateAction... actions) {
        if (initializeState < 0 || initializeState >= actions.length) {
            throw new IllegalArgumentException("initializeState out of range");
        }
        initState = initializeState;
        state = initializeState;
        this.updater = stateUpdater;
        this.actions = actions;
    }

    public int getState() {
        return state;
    }

    public void registerListener(int state, StateUpdateListener listener) {
        listeners.add(new IndexEntry<>(state, listener));
    }

    private void callUpdate(int from, int to) {
        if (from != to) {
            for (var entry : listeners) {
                if (entry.index() == from) {
                    entry.val().onUpdate(false);
                }
                if (entry.index() == to) {
                    entry.val().onUpdate(true);
                }
            }
        }
    }

    boolean stepping = false;

    public void setState(int state) {
        if (stepping) {
            throw new IllegalStateException("Set during state running");
        } else {
            setStateInternal(state);
        }
    }

    private void setStateInternal(int state) {
        int oldState = this.state;
        this.state = state;
        callUpdate(oldState, state);
    }

    public void markForEndState() {
        currentEnd = true;
    }

    public void step() {
        stepping = true;
        try {
            currentEnd = false;
            setStateInternal(updater.update(this, state));
            for (int i = 0; i < actions.length && !currentEnd; i++) {
                StateAction action = actions[state];
                setStateInternal(action.step(this));
            }
        } finally {
            stepping = false;
        }
    }

    public interface StateAction {
        int step(StateMachine machine);
    }

    public interface StateUpdater {
        int update(StateMachine machine, int status);
    }

    public interface StateUpdateListener {
        void onUpdate(boolean isOn);
    }
}
