# Phase 2 — Authentication, Roles and Study Access

## Delivered

- User registration and login endpoints under /api/v1/auth.
- BCrypt password hashing (work factor 12).
- Stateless JWT bearer authentication.
- Spring Security filter chain protecting API routes while permitting authentication routes and Actuator health.
- Seeded roles: ADMIN, DATA_MANAGER, INVESTIGATOR, REVIEWER.
- Study access levels: READ, EDIT, REVIEW, ADMIN, enforced by StudyAccessService in study-scoped controllers.
- New self-registered accounts receive the DATA_MANAGER role; study access must be granted separately.

## Endpoints

- POST /api/v1/auth/register
- POST /api/v1/auth/login

Protected requests use Authorization: Bearer <accessToken>. JWT expiration defaults to one hour and can be configured using JWT_EXPIRATION_MS.

## Configuration

Set a unique Base64-encoded 256-bit JWT secret using JWT_SECRET. Do not commit production secrets. Database and JWT configuration are supplied through environment variables.

## Important limitations

- Registration is public in the current filter configuration; production deployment needs an invitation/approval flow and abuse controls such as rate limiting and login throttling.
- Token revocation/refresh, MFA, password reset, account lockout and administrative access-grant APIs are not evidenced as implemented in this phase.
- Role and study-access administration must be provisioned through trusted operational/database processes.
- This implementation is not a validated identity system for regulated clinical use. Use synthetic data only.
