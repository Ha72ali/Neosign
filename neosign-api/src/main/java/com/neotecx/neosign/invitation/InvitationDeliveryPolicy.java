package com.neotecx.neosign.invitation;

/**
 * Decides whether a queued invitation e-mail may still be delivered. Framework-free so that every
 * rule can be unit tested. The worker builds a {@link State} from the current database rows
 * immediately before sending.
 */
public final class InvitationDeliveryPolicy {

    public record State(
            boolean tenantActive,
            boolean requestSent,
            boolean invitationPresent,
            String currentTokenHash,
            String queuedTokenHash,
            boolean revoked,
            boolean consumed,
            boolean expired,
            boolean guestParticipant,
            boolean participantReady,
            boolean payloadPresent) {
    }

    public record Decision(boolean deliver, String reason) {
    }

    private InvitationDeliveryPolicy() {
    }

    /** Rules are checked in a fixed order so the recorded reason is deterministic. */
    public static Decision decide(State s) {
        if (!s.tenantActive()) {
            return skip("Tenant is not active");
        }
        if (!s.requestSent()) {
            return skip("Signing request is no longer active");
        }
        if (!s.guestParticipant()) {
            return skip("Participant is not an external recipient");
        }
        if (!s.participantReady()) {
            return skip("Participant is no longer ready to act");
        }
        if (!s.invitationPresent()) {
            return skip("Invitation no longer exists");
        }
        if (s.queuedTokenHash() == null || !s.queuedTokenHash().equals(s.currentTokenHash())) {
            return skip("Invitation was replaced by a newer link");
        }
        if (s.revoked()) {
            return skip("Invitation was revoked");
        }
        if (s.consumed()) {
            return skip("Invitation was already used");
        }
        if (s.expired()) {
            return skip("Invitation has expired");
        }
        if (!s.payloadPresent()) {
            return skip("Token payload is no longer available");
        }
        return new Decision(true, "Deliverable");
    }

    private static Decision skip(String reason) {
        return new Decision(false, reason);
    }
}
