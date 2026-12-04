package com.neotecx.neosign.webhook;

import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;

/** Catalogue of webhook event types. Names are part of the public integration contract. */
public final class WebhookEventTypes {

    public static final String SIGNING_REQUEST_CREATED = "signing_request.created";
    public static final String SIGNING_REQUEST_SENT = "signing_request.sent";
    public static final String RECIPIENT_READY = "recipient.ready";
    public static final String INVITATION_ISSUED = "invitation.issued";
    public static final String INVITATION_REVOKED = "invitation.revoked";
    public static final String RECIPIENT_SIGNED = "recipient.signed";
    public static final String RECIPIENT_APPROVED = "recipient.approved";
    public static final String RECIPIENT_REJECTED = "recipient.rejected";
    public static final String SIGNING_REQUEST_COMPLETED = "signing_request.completed";
    public static final String SIGNING_REQUEST_CANCELLED = "signing_request.cancelled";

    public static final Set<String> ALL = Set.of(
        SIGNING_REQUEST_CREATED,
        SIGNING_REQUEST_SENT,
        RECIPIENT_READY,
        INVITATION_ISSUED,
        INVITATION_REVOKED,
        RECIPIENT_SIGNED,
        RECIPIENT_APPROVED,
        RECIPIENT_REJECTED,
        SIGNING_REQUEST_COMPLETED,
        SIGNING_REQUEST_CANCELLED
    );

    private WebhookEventTypes() {
    }

    /** Validates and normalises a subscription filter to a sorted, de-duplicated CSV. */
    public static String normalizeFilter(Collection<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new IllegalArgumentException("At least one event type is required");
        }
        TreeSet<String> sorted = new TreeSet<>();
        for (String type : requested) {
            if (type == null || !ALL.contains(type)) {
                throw new IllegalArgumentException("Unsupported event type: " + type);
            }
            sorted.add(type);
        }
        return String.join(",", sorted);
    }
}
