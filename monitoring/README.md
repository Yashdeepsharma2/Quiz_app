# QuizX backend monitoring

Cloud Logging + Cloud Monitoring alert configuration. Defined here as
code so the same policies apply consistently across staging and prod.

## Files

- **`alerting.yaml`** — six alert policies covering payment-flow errors,
  generic CF error spikes, deleteMyAccount, submitTestAttempt, matchmaking
  handlers, and scheduled-cleanup failures. See inline comments in the
  file for the rationale per policy.

## Apply to a project

These commands assume `gcloud` is installed, the active project matches
the target Firebase project, and the operator has `roles/monitoring.editor`
plus `roles/monitoring.notificationChannelEditor`.

### 1. Create the notification channel

```bash
gcloud alpha monitoring channels create \
  --display-name="QuizX oncall" \
  --type=email \
  --channel-labels=email_address=oncall@studypur.com
```

The command prints the channel id; export it:

```bash
export NOTIFICATION_CHANNEL_ID="$(gcloud alpha monitoring channels list \
  --filter='displayName:"QuizX oncall"' --format='value(name)')"
```

For PagerDuty / Slack: replace `--type=email` with `--type=pagerduty`
or `--type=slack` and supply the appropriate channel-labels (see
`gcloud alpha monitoring channels descriptors describe <type>`).

### 2. Substitute the channel id and apply

```bash
envsubst < monitoring/alerting.yaml > /tmp/alerting.applied.yaml
gcloud alpha monitoring policies create \
  --policy-from-file=/tmp/alerting.applied.yaml
```

Re-applying updates existing policies (the `displayName` field acts
as the identifier).

### 3. Verify

```bash
gcloud alpha monitoring policies list \
  --filter='displayName:"QuizX"' \
  --format='table(displayName, enabled, conditions[].displayName)'
```

You should see all six policies enabled.

## Coverage matrix

| Policy | Severity | Trigger |
|---|---|---|
| Payment flow errors | CRITICAL | Any error in createRazorpayOrder / verifyPayment / requestRefund / processRefund / processPayoutApproval |
| CF error rate spike | HIGH | 5+ errors per 5min across all CFs |
| deleteMyAccount error | HIGH | Any error from deleteMyAccount |
| submitTestAttempt failures | MEDIUM | 3+ errors in 10min |
| Matchmaking handler errors | MEDIUM | Any error in battle / live-session handlers |
| Crashlytics issue created/regressed | CRITICAL | Cloud Audit Log from Crashlytics issue creation or velocity-regression event |
| Crashlytics ANR spike | HIGH | Same audit log filtered to `issueType=ANR` |
| Scheduled cleanup failures | LOW | Same cleanup job fails twice in 1h |

## Crashlytics velocity alerts — additional one-time setup

The Crashlytics policies above route Cloud Audit Log events through
our oncall channel, but **Firebase only emits those audit logs when
the Console-side velocity alert is enabled**. Do this ONCE per
project at install time:

1. Open <https://console.firebase.google.com/project/_/crashlytics> for
   the target project (replace `_` with the actual project id).
2. Click the gear icon → "Velocity alerts".
3. Toggle "On" for both Crash Velocity and ANR Velocity alerts.
4. Threshold defaults are sensible (1% of crash-free users); tune
   per-app size if needed. The Console-side alert sends an email
   to the project owner; the Cloud Logging policies above mirror
   the same event onto our oncall channel.

After this is set, every velocity event hits BOTH the Console email
AND our pager — pick one and silence the other if you don't want
double notification.

## What's NOT covered (deliberate)

- **Latency / cold-start tracking**: `firebase-perf` already produces
  this on the Android side. Server-side traces would be Cloud Trace
  config, separate effort.
- **Per-user / per-uid spikes**: Cloud Logging filters can't aggregate
  cleanly by `jsonPayload.userId` without a sink to BigQuery. Add later
  if abuse becomes a concern.
- **Razorpay webhook failures**: the webhook is HMAC-signature gated;
  failures show up in payment-flow alerts when the signed-but-invalid
  branch fires. A dedicated alert for "valid signature but unknown
  order" would catch infrastructure-level fraud attempts but isn't
  high-priority right now.
- **App version filtering**: every alert above fires on whatever
  versionCode is in production at the time. If you ship a regression,
  you'll see the spike across all live versions. Tagging by
  `release_tag` for staged rollouts is a future BigQuery-sink job.
