package com.traceback.tracebackapi.auth;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repository for looking up active API keys by their SHA-256 hash. */
public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {

  Optional<ApiKey> findByKeyHashAndRevokedFalse(String keyHash);
}
