---
trigger: always_on
description: Telecom-specific build, deploy, flags, and testing guidelines.
---

# Telecom Development Guidelines

## Building and Deploying

To build and deploy the Telecom mainline module, run:

```bash
OVERRIDE_PRODUCT_COMPRESSED_APEX=false m com.google.android.telephonycore
adb install "$OUT/system/apex/com.google.android.telephonycore.apex"
adb reboot
```

## Trunk Stable Flags

Trunk stable flags are stored in `packages/modules/Telephony/telecom/flags/`.

*   **General Bugfixes (No APIs):** Use `packages/modules/Telephony/telecom/flags/bugfix_flags.aconfig`
*   **API-Related Changes:** Use `packages/modules/Telephony/telecom/flags/module_flags.aconfig`

## Unit Tests

When writing unit test changes in `packages/services/Telecomm/tests`:
*   **Do not use reflection** when writing the tests.
*   Prefer designing the tested code using dependency injection so that tests are more self contained.

## CTS Tests

CTS tests for Telecom are located in:
*   `cts/tests/tests/telecom`
*   `cts/tests/tests/telecom-apps`
*   `cts/tests/tests/telecom-cuj`
