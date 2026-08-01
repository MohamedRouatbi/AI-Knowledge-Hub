# ADR 0005 — Access and refresh token strategy

- **Status:** Accepted
- **Date:** 2026-08-01
- **Phase:** P1

## Context

Every request in the platform is authenticated by a token minted by
auth-service and validated at the gateway. The design has to work for seven
services without distributing a signing secret to all of them.

## Decision 1 — Asymmetric signing (RS256) with a JWKS endpoint

auth-service holds an RSA keypair and publishes the public half at
`/.well-known/jwks.json`. The gateway validates via `jwk-set-uri`.

**Why not a shared HMAC secret:** with HS256 every service that validates a
token also holds the key that *mints* them. One compromised downstream service
would be able to forge a token for any user in any tenant. With RS256 the
signing key never leaves auth-service, and rotating it requires no redeploy of
anything downstream.

**Cost:** in development, no keypair is configured, so the service generates an
ephemeral one at startup and logs a warning. That means restarts invalidate
outstanding access tokens, and two instances would sign with different keys.
Acceptable on a laptop; `JWT_PRIVATE_KEY_PEM` / `JWT_PUBLIC_KEY_PEM` must come
from a secret anywhere else. This is a P7 (Kubernetes) task.

The JWKS endpoint publishes `toPublicJWK()`. Getting that wrong would serve the
private key to the internet, so `JwksControllerTest` asserts the RSA private
parameters (`d`, `p`, `q`, `dp`, `dq`, `qi`) are absent.

## Decision 2 — Two different kinds of credential

| | Access token | Refresh token |
|---|---|---|
| Form | Signed JWT | Opaque random (256-bit) |
| Lifetime | 15 minutes | 7 days |
| Validated by | Signature only, no DB hit | Database lookup |
| Revocable | No | Yes |

The access token is self-describing so the gateway validates it without a
round trip. The refresh token carries no claims — its meaning comes entirely
from a database row, which is precisely what makes it revocable. Short access
token lifetime is what bounds the damage of that non-revocability.

Only a **SHA-256 hash** of the refresh token is stored, for the same reason
passwords are hashed: a database leak must not yield usable credentials.

## Decision 3 — Rotation with replay detection

Every refresh consumes the presented token and issues a new one. A token
presented *after* it was already rotated means either theft or a broken client;
we cannot tell which holder is legitimate, so **all** of that user's tokens are
revoked and the session ends.

> **Implementation note, learned the hard way.** The revoke-all must run in
> `Propagation.REQUIRES_NEW`. The replay path revokes and then throws to reject
> the request — and if the revocation joins the caller's transaction, that
> exception rolls it back. The stolen token stays valid and the security
> response silently does nothing. `AuthFlowIT.refreshRotatesAndDetectsReplay`
> exists to catch exactly this, and did.

## Decision 4 — Uniform failure on login

Wrong password, unknown email and unknown organisation all return the same
`401 invalid_credentials`. Distinguishing them lets an attacker enumerate which
organisations and addresses exist. The miss path also performs a throwaway hash
so a non-existent account does not answer measurably faster than a wrong
password.
