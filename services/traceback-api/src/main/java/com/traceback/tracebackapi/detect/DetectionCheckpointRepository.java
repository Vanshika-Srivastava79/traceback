package com.traceback.tracebackapi.detect;

import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for reading and updating per-service {@link DetectionCheckpoint} cursors. */
public interface DetectionCheckpointRepository extends JpaRepository<DetectionCheckpoint, String> {}
