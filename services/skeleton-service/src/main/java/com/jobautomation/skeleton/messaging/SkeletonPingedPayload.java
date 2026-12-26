package com.jobautomation.skeleton.messaging;

/** Payload of the SkeletonPinged event (schema version 1). */
public record SkeletonPingedPayload(String pingId, String message, boolean fail) {}
