package com.traceback.tracebackapi.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** JPA entity representing an API key record in {@code api_keys} (stores SHA-256 hash only). */
@Entity
@Table(name = "api_keys")
public class ApiKey {

  @Id
  @Column(nullable = false, updatable = false)
  private UUID id;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(name = "key_hash", nullable = false, unique = true, length = 64)
  private String keyHash;

  @Column(name = "created_at", nullable = false)
  private OffsetDateTime createdAt;

  @Column(nullable = false)
  private boolean revoked;

  protected ApiKey() {}

  public ApiKey(UUID id, String name, String keyHash, OffsetDateTime createdAt, boolean revoked) {
    this.id = id;
    this.name = name;
    this.keyHash = keyHash;
    this.createdAt = createdAt;
    this.revoked = revoked;
  }

  public UUID getId() { return id; }
  public String getName() { return name; }
  public String getKeyHash() { return keyHash; }
  public OffsetDateTime getCreatedAt() { return createdAt; }
  public boolean isRevoked() { return revoked; }
}
