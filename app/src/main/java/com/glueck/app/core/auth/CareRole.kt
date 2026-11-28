package com.glueck.app.core.auth

/**
 * Scope / role labels aligned with Glueck proposal section II (Người dùng và phạm vi quyền).
 * Actual permissions are enforced server-side and via AccessChecker (C02), never solely by client role.
 */
enum class CareRole {
    OWNER,
    CARE_RECIPIENT,
    FAMILY_CAREGIVER,
    EXTERNAL_HELPER,
    VIEW_ONLY,
}
