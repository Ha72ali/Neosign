package com.neotecx.neosign.invitation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.neotecx.neosign.invitation.InvitationDeliveryPolicy.State;
import org.junit.jupiter.api.Test;

class InvitationDeliveryPolicyTest {

    private static State deliverable() {
        return new State(true, true, true, "hash-a", "hash-a", false, false, false, true, true, true);
    }

    @Test
    void deliversCurrentUnusedInvitation() {
        var d = InvitationDeliveryPolicy.decide(deliverable());
        assertTrue(d.deliver());
        assertEquals("Deliverable", d.reason());
    }

    @Test
    void skipsWhenTenantInactive() {
        var s = new State(false, true, true, "hash-a", "hash-a", false, false, false, true, true, true);
        assertFalse(InvitationDeliveryPolicy.decide(s).deliver());
    }

    @Test
    void skipsWhenRequestNotSent() {
        var s = new State(true, false, true, "hash-a", "hash-a", false, false, false, true, true, true);
        assertEquals("Signing request is no longer active", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsInternalParticipants() {
        var s = new State(true, true, true, "hash-a", "hash-a", false, false, false, false, true, true);
        assertEquals("Participant is not an external recipient", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsWhenParticipantNoLongerReady() {
        var s = new State(true, true, true, "hash-a", "hash-a", false, false, false, true, false, true);
        assertEquals("Participant is no longer ready to act", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsWhenInvitationMissing() {
        var s = new State(true, true, false, null, null, false, false, false, true, true, true);
        assertEquals("Invitation no longer exists", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsReplacedInvitation() {
        var s = new State(true, true, true, "hash-b", "hash-a", false, false, false, true, true, true);
        assertEquals("Invitation was replaced by a newer link", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsWhenQueuedHashUnknown() {
        var s = new State(true, true, true, "hash-a", null, false, false, false, true, true, true);
        assertFalse(InvitationDeliveryPolicy.decide(s).deliver());
    }

    @Test
    void skipsRevokedInvitation() {
        var s = new State(true, true, true, "hash-a", "hash-a", true, false, false, true, true, true);
        assertEquals("Invitation was revoked", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsConsumedInvitation() {
        var s = new State(true, true, true, "hash-a", "hash-a", false, true, false, true, true, true);
        assertEquals("Invitation was already used", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsExpiredInvitation() {
        var s = new State(true, true, true, "hash-a", "hash-a", false, false, true, true, true, true);
        assertEquals("Invitation has expired", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void skipsWhenPayloadRemoved() {
        var s = new State(true, true, true, "hash-a", "hash-a", false, false, false, true, true, false);
        assertEquals("Token payload is no longer available", InvitationDeliveryPolicy.decide(s).reason());
    }

    @Test
    void revocationTakesPrecedenceOverExpiry() {
        var s = new State(true, true, true, "hash-a", "hash-a", true, true, true, true, true, true);
        assertEquals("Invitation was revoked", InvitationDeliveryPolicy.decide(s).reason());
    }
}
