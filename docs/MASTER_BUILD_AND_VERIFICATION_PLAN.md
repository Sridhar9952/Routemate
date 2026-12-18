# RouteMate Rider — Master Build & Verification Plan

**Project:** RouteMate Rider Android app  
**Repository:** `Sridhar9952/Routemate`  
**Application ID:** `com.routemate.rider`  
**Backend:** Supabase project in ap-south-1  
**Live-share edge:** Supabase Edge Function `trip-share` → Cloudflare Worker `routemate-rider-api`  
**Primary client:** Android phone; English UI.

This document is the implementation baseline. A successful Gradle build is necessary but is not proof that the complete app works on a real phone. Each feature must pass its own verification checklist before being marked complete.

## 1. Product outcome

A rider must be able to sign in, record a work shift from start to finish, capture odometer evidence, track GPS in the background, travel to the dispatch centre, record parcel collection, complete delivery audit, close the trip, share a live location link only while the trip is active, and review trips, fuel, salary and reports. The app must preserve work safely through app restarts and temporary network loss.

The app is for Android mobile. The rider-facing interface remains English-only. It must be readable on small screens, use clear touch targets, and never depend on a desktop layout.

## 2. Agreed operating rules

- Vehicle: Honda Activa 125 (editable vehicle record; do not hard-code a registration number).
- Work route: home → Medavakkam Dispatch Centre → delivery area → trip close.
- GPS trip tracking starts only after the rider starts a trip and must stop after a confirmed trip close.
- DC arrival is a workflow milestone; geofence detection must never silently move a rider into the next stage when location accuracy is poor.
- Starting and ending odometer values require a photo, OCR suggestion and rider confirmation; OCR is not authoritative.
- Parcel counts must reconcile: collected = delivered + undelivered + returned + RTO (unless the rider explicitly records a documented adjustment).
- Live-share URL must be unguessable, read-only, revocable, and expose no location after trip closure.
- Salary reference: ₹800/day, paid for days 1–15 on the 25th and days 16–month-end on the 10th of the following month. Keep rate and calendar rules configurable rather than burying them in UI code.
- Keep credentials and privileged Supabase keys off-device. Only the publishable key may be present in the app.

## 3. End-to-end workflow and acceptance criteria

### A. Authentication and rider profile
1. Sign in / create account using Supabase Auth.
2. Refresh expired sessions safely; sign out must clear local auth state.
3. Load or create the rider profile and active vehicle.
4. Do not start GPS automatically just because the rider logs in.
5. Show a clear offline / expired-session state.

**Pass:** valid login survives app restart; expired or invalid session returns to login without losing locally saved active-trip data.

### B. Start trip and odometer
1. Rider starts a new trip.
2. Capture starting odometer photo using native CameraX.
3. Run on-device OCR; show extracted reading as an editable suggestion.
4. Rider confirms or manually enters the reading.
5. Create the cloud trip using the canonical status and stage enums.
6. Save photo to private Supabase Storage and link its path to the trip.
7. Start Android foreground GPS service only after permission is granted.

**Pass:** photo and reading are associated with the correct trip; cancel/retry works; no duplicate trip is created by double taps or retries.

### C. Travel to Dispatch Centre
1. Record GPS points while the trip is active.
2. Calculate distance using validated points, rejecting stale, inaccurate and implausible jumps.
3. Display distance, speed, elapsed time and GPS accuracy.
4. Show departure time and DC arrival time.
5. Detect arrival only after multiple reliable fixes within the configured geofence; retain a manual confirmation path.

**Pass:** background tracking continues with screen off; battery optimisation behaviour is documented; trip state survives process death; distance does not jump on GPS drift.

### D. Parcel collection / runsheet
1. Record runsheet number and parcel counts by service/client.
2. Save collected count and collection timestamp to a runsheet record.
3. Prevent starting delivery if the collection is empty or invalid.
4. Keep the runsheet linked to the current trip and signed-in rider.

**Pass:** saved counts reload after app restart and match the trip summary.

### E. Delivery and parcel audit
1. Rider starts delivery.
2. Record delivered, undelivered, returned and RTO counts.
3. Validate total audit against collected parcels.
4. Save audit to the runsheet and trip atomically or with a recoverable sync process.
5. Capture end odometer and confirm reading.

**Pass:** invalid totals cannot be submitted; app restart does not reset entered audit; saved server values match the displayed values.

### F. Trip close
1. Show a final summary: times, odometer distance, GPS distance, route segments, parcels, fuel estimate and evidence status.
2. Rider confirms Save Trip.
3. Backend marks trip completed and deactivates all share sessions.
4. GPS queue is drained or explicitly marked pending; no new location points may be accepted after closure.
5. Stop foreground service and clear only the completed trip's active tracking state.

**Pass:** trip is completed exactly once; share page immediately stops exposing coordinates; no late GPS upload reactivates or updates a completed trip.

### G. Live share
1. Authenticated rider requests a link for their own active trip.
2. Edge Function verifies JWT, ownership and active status.
3. Generate or reuse a secure random token; store only server-side session metadata.
4. Share page refreshes location while active.
5. Ended/revoked/invalid links return a safe ended/invalid state with no last-known coordinates.

**Pass:** another person can open the link without signing in; cannot access another trip; link stops showing location on trip end; copied link works in WhatsApp/SMS/browser. A moving map marker is not the same as a road-following route line.

### H. Trips, vehicle, fuel, salary and reports
- Trip history: server-backed, date grouped, status and totals accurate.
- Vehicle: editable vehicle details and odometer.
- Fuel: litres, price/litre, amount, date, station, odometer and receipt; calculate consumption only from valid odometer intervals.
- Salary: attendance/work-off/absent records, pay periods, daily rate, deductions, bank credit reconciliation and printable statement.
- Reports: date-range filters and CSV/PDF export; distinguish actual values from estimates.

**Pass:** totals reconcile with underlying trip/fuel/pay records; no hard-coded demo records appear as real user records.

## 4. Backend data ownership

Use Supabase as the source of truth. The current schema includes:
- `profiles`, `vehicles`, `trips`
- `trip_locations`, `trip_photos`
- `runsheets`, `parcels`
- `fuel_logs`, `expenses`
- `pay_periods`, `salary_bank_transactions`, `rider_bank_accounts`
- `trip_share_sessions`

Every user-owned table must have RLS policies for select/insert/update/delete scoped to `auth.uid() = user_id` (or the corresponding profile key). Storage bucket `routemate-private` must be private and its policies must scope each object to the authenticated user's folder. Service-role credentials may only be used in trusted server functions.

Before changing schema, inspect existing constraints, policies, indexes and foreign keys. Do not run destructive migrations against live user data.

## 5. Canonical trip state model

Use one consistent mapping in all layers:

| UI stage | Database `status` | Database `current_stage` |
|---|---|---|
| `toDC` | `to_dc` | `to_dc` |
| `atDC` | `at_dc` | `at_dc` |
| `ready` | `at_dc` | `ready` |
| `deliv` | `delivery` | `delivery` |
| `idle/done` | `completed` | `completed` |

The `trips.status` CHECK constraint currently permits only `planned`, `to_dc`, `at_dc`, `delivery`, `completed`, and `cancelled`. Never write UI labels such as `in_progress` into this column. Convert stages at a single boundary function and test every enum value.

## 6. Reliability and security requirements

- Disable Android backup for app-private auth/session and trip state unless a deliberate encrypted backup design is implemented.
- Never log access tokens, publishable keys, bank account numbers, or full share tokens.
- Use HTTPS only for backend and share endpoints.
- Validate all user inputs and server responses.
- Handle duplicate taps, retries, offline writes, app process death and clock changes.
- Persist pending writes in a bounded, versioned local queue; retry with backoff; remove a queue item only after server acknowledgement.
- Do not upload queued GPS points after a trip has ended.
- Use idempotency or unique constraints for trip creation, runsheet submission, audit and salary entries.
- Keep odometer images in private storage; use short-lived signed URLs only when needed.
- A share token is a bearer credential: never place it in analytics or diagnostic logs.

## 7. Implementation order

1. Freeze and document current requirements and database contract.
2. Audit all UI actions against the Supabase schema and RLS policies.
3. Fix trip-state mapping, trip creation, restore and completion transaction.
4. Make GPS persistence and offline queue lifecycle safe.
5. Complete runsheet and parcel audit persistence.
6. Complete private photo upload and evidence retrieval.
7. Verify live-share lifecycle, revocation and privacy.
8. Reconcile fuel, attendance, salary and reports against actual database records.
9. Harden Android permissions, foreground service, lifecycle, backup and WebView.
10. Add automated JS checks, backend contract tests and Android build checks.
11. Install on a physical Android phone and run the full acceptance scenario.
12. Publish a versioned APK only after the physical-device checklist passes.

## 8. Required test matrix

| Test | Expected result |
|---|---|
| Fresh install, no permissions | Login works; no GPS service starts |
| Deny precise location | Clear explanation; trip cannot claim GPS tracking |
| Camera cancel | Return to workflow; retry/manual entry remains available |
| Odometer OCR wrong | Rider can edit and confirm correct value |
| Network off at trip start | Local trip remains recoverable; cloud status shown as pending |
| Network returns | Pending trip syncs once without duplicate |
| App killed during trip | Active trip restores; GPS tracking state is accurate |
| Screen locked for 30 minutes | Foreground GPS service continues or reports OS restriction |
| Poor GPS accuracy | No false geofence arrival or distance spike |
| Parcel mismatch | Audit save is blocked with exact difference |
| Share link opened by another phone | Only permitted live trip fields are shown |
| Trip completed | Share page exposes no coordinates; GPS service stops |
| Late queued location | Rejected/omitted after trip closure |
| Expired login | Re-authentication does not erase pending local work |
| Fuel/pay period boundary | Correct period and totals |
| Android upgrade / backup restore | No leaked credentials or corrupted active trip |
| APK installation | Installs, launches and completes end-to-end workflow |

## 9. Current audit findings (18 December 2026)

These are confirmed from the current repository and Supabase schema inspection; they are not claims that the app has already passed the tests.

1. The recent status CHECK failure was addressed by mapping UI trip stages to allowed database statuses.
2. The current loader restores `current_stage` directly. It must normalize both older camelCase values and canonical database values before rendering.
3. The app's current stage writes are inconsistent: trip creation writes `toDC`, parcel collection writes `ready`, and general sync writes the UI stage. Normalize this at one boundary.
4. The trip close handler calls `syncRemoteTrip()` and then issues a completion PATCH. Because `syncRemoteTrip()` can return early while another sync is in progress, completion needs a serialized, awaited save operation.
5. The GPS upload queue is not clearly scoped to a trip in local persistence and must be prevented from flushing after closure or into a later trip.
6. AndroidManifest currently has `android:allowBackup="true"`; this conflicts with the intended protection of local session/trip data and needs a deliberate backup policy.
7. The current share page refreshes the latest GPS coordinate in a Google Maps iframe every seven seconds. It does **not** yet draw a road-following route polyline or provide Google Routes API departure/arrival ETA.
8. Current Android Actions workflow checks JavaScript syntax and builds a debug APK. It does not run a full backend contract test or physical-device test.
9. The current Supabase schema contains runsheets and parcels, but the rider UI's visible parcel collection/audit path must be verified to write those normalized records, not only JSON summaries on the trip.
10. Fuel, pay period, salary and reports must be validated against their table schemas and real rows; sample/demo data must never be presented as actual user data.

## 10. Definition of “complete”

The app is complete only when:
- every required workflow step works on the target Android phone;
- server records, local UI and reports agree;
- offline recovery and duplicate prevention pass;
- live share is private and stops on closure;
- Android background GPS works under real device power-management conditions;
- the release APK installs and the full end-to-end acceptance test is recorded.

A green CI build alone is not the definition of done.
