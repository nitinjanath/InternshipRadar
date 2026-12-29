package com.internshipradar.autofill;

/** Writes a draft answer to one application question. The user always edits and submits it themselves. */
public interface AnswerDrafter {

    /** False when no AI provider is configured; the UI then explains how to switch drafts on. */
    boolean enabled();

    /** Throws DraftException with a message safe to show the user. */
    String draft(DraftPrompt prompt);

    class DraftException extends RuntimeException {
        public DraftException(String message) {
            super(message);
        }
    }
}
