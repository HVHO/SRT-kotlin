# Task 3 parity matrix

This document freezes the offline parity foundation for the Kotlin port before transport and behavior implementation begin.

- Machine-readable source: `src/test/resources/parity/parity-matrix.json`
- Kotlin offline tests: `src/test/kotlin/io/github/hvho1119/srt/SrtMockFixtureTest.kt`, `src/test/kotlin/io/github/hvho1119/srt/SrtParityMatrixTest.kt`
- Fixture roots:
  - `src/test/resources/fixtures/python/mock_responses/`
  - `src/test/resources/fixtures/canonical/`

| Row ID | Feature area | Python source of truth | Kotlin tests | Kotlin fixtures |
| --- | --- | --- | --- | --- |
| `login-phone` | Login by phone number with failure variants | `tests/test_srt_mock.py:45-69`, `SRT/srt.py:99-143` | `SrtMockFixtureTest.phoneLoginFixtureUsesPythonMode3AndHyphenStripping`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/python/mock_responses/login_success.json`, `fixtures/python/mock_responses/login_fail_password.json`, `fixtures/python/mock_responses/login_fail_no_user.json` |
| `login-email` | Login by email (synthetic canonical parity) | `SRT/srt.py:99-123` | `SrtMockFixtureTest.syntheticLoginFixturesCoverEmailAndMembershipModes`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/auth/login_success_email.json` |
| `login-membership-id` | Login by membership id (synthetic canonical parity) | `SRT/srt.py:99-123` | `SrtMockFixtureTest.syntheticLoginFixturesCoverEmailAndMembershipModes`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/auth/login_success_membership_id.json` |
| `logout` | Logout success response | `tests/test_srt_mock.py:72-80`, `SRT/srt.py:145-162` | `SrtMockFixtureTest.logoutFixtureClearsIdentityFields`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/python/mock_responses/logout_success.json` |
| `search` | Search request/response parity and seat availability semantics | `tests/test_srt.py:32-40`, `SRT/srt.py:164-303`, `SRT/train.py:8-80` | `SrtMockFixtureTest.searchAndReservationFixturesStayCrossLinked`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/search/search_suseo_busan.json`, `fixtures/canonical/search/search_suseo_daejeon_waitlist.json` |
| `reserve` | Reservation request selection and reservation linkage | `tests/test_srt.py:69-95`, `SRT/srt.py:393-514` | `SrtMockFixtureTest.searchAndReservationFixturesStayCrossLinked`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/reserve/reserve_general_success.json` |
| `reservations` | Reservation listing with paid/unpaid coverage | `tests/test_srt.py:43-45`, `SRT/srt.py:556-597` | `SrtMockFixtureTest.reservationsAndTicketFixturesStayLinked`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/reservations/list_reservations_mixed.json` |
| `ticket-detail` | Ticket lookup for reservation ids | `SRT/srt.py:598-637` | `SrtMockFixtureTest.reservationsAndTicketFixturesStayLinked`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/tickets/ticket_detail_pnr0000001.json`, `fixtures/canonical/tickets/ticket_detail_pnr0000002.json` |
| `cancel` | Reservation cancel success | `tests/test_srt.py:69-95`, `SRT/srt.py:639-675` | `SrtMockFixtureTest.searchAndReservationFixturesStayCrossLinked`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/cancel/cancel_success_pnr0000001.json` |
| `standby-and-options` | Standby reservation parity plus option toggles | `tests/test_srt.py:47-67`, `SRT/srt.py:367-555` | `SrtMockFixtureTest.standbyFixturesPreserveWaitlistAndOptionFlags`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/canonical/standby/standby_reserve_success.json`, `fixtures/canonical/standby/standby_option_success_wait0000001.json` |
| `payment-results` | Payment success/failure result mapping from Python mock fixtures | `tests/test_srt_mock.py:117-367`, `SRT/srt.py:677-755`, `docs/advanced.md:44-74` | `SrtMockFixtureTest.paymentFixturesPreservePythonCodesAndMessages`, `SrtParityMatrixTest.parityMatrixIncludesAllPlannedRows` | `fixtures/python/mock_responses/pay_with_card_success.json`, `fixtures/python/mock_responses/pay_with_card_fail_bad_request.json`, `fixtures/python/mock_responses/pay_with_card_fail_cant_installment.json`, `fixtures/python/mock_responses/pay_with_card_fail_card_password.json`, `fixtures/python/mock_responses/pay_with_card_fail_expired_card.json`, `fixtures/python/mock_responses/pay_with_card_fail_invalid_auth_number.json`, `fixtures/python/mock_responses/pay_with_card_fail_invalid_card_number.json`, `fixtures/python/mock_responses/pay_with_card_fail_invalid_expiration_date.json`, `fixtures/python/mock_responses/pay_with_card_fail_invalid_reservation.json`, `fixtures/python/mock_responses/pay_with_card_fail_over_limit.json`, `fixtures/python/mock_responses/pay_with_card_fail_suspension_card.json` |

## Notes

- Python mock assets are ported byte-for-byte into the `python/mock_responses` fixture directory.
- Search/reserve/reservations/ticket lookup/cancel/standby canonical fixtures are synthetic because the Python repo currently covers those flows mainly through live tests rather than committed mock payloads.
- The parity JSON file is the authoritative completeness source used by `*Parity*` tests to reject missing rows and orphaned fixtures.
