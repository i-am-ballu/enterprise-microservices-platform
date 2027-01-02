# AWS-A — Minimal staging readiness

Source preparation only. No AWS account inspection, provisioning or deployment. Keep local development and isolated tests independent. The approved Phase 7.20 baseline is 1,300 unique cases. Preserve private evidence outside Git.

## Decision — defer cloud work until the MVP is accepted

Run Phases 7.21–7.25 locally. AWS-B (eligibility and provisioning), AWS-C (installation, migration and activation) and AWS-D (cloud verification and recovery) are deferred until formal Phase 7.25 closure. No operator action on AWS is needed now. Before resuming, review the then-current release, schema, prices, eligibility and security requirements. Obtain separate authorization before provisioning, migration or deployment.

The offline staging build generated the login prerender and client shell. The focused Angular run passed 14 cases, including 12 existing cases and two new staging-origin cases. The cumulative source verification inventory is 1,302 unique cases. The V15 checks below describe the Phase 7.20 baseline only. Extend them for any subsequent migrations without dropping the historical checks.

The templates have not run on Ubuntu. Validate Nginx routing, certificate renewal, systemd credential binding, MySQL compatibility and resource limits before activation. The browser validates origin shape, not ownership of an IP. Restrict the actual host in Nginx and verify its certificate. The tunnel is a separate mode.

## First gate — eligibility and cost

Use the existing account's Billing console to confirm plan, opening date, expiry, active offers, remaining usage across regions, unexpired credit amounts, exclusions and Mumbai service restrictions. Confirm that the intended instance, encrypted gp3 storage, IPv4, backup storage, snapshots, data transfer and management path are allowed and covered. Record any remaining charges including tax before authorizing anything. Never upgrade the plan implicitly. If no approved spend covers a gap, stop.

Prefer one time-boxed Ubuntu 24.04 EC2 host in ap-south-1. Use a public subnet with an internet gateway and no NAT, load balancer or DNS zone. Start with 4 GiB and two vCPUs. Prefer t4g.medium only if permitted and the ARM64 Java 21, MySQL 8.4 LTS, management agent and dependency combination is verified. Otherwise evaluate eligible x86 c7i-flex.large or t3.medium. A Free Tier label does not make every instance or expense free. Avoid a combined database and JVM on a micro host.

Public Mumbai on-demand compute reference per hour in USD from AWS regional price lists:
t4g.medium 0.0224, t3.medium 0.0448, c7i-flex.large 0.08479. Split alternative t4g.small 0.0112 plus Single-AZ RDS db.t4g.micro 0.021. Add IPv4, volumes and backup retention. Requote at approval. For a split deployment use a private DB subnet group in two AZs, no public database, ingress only from application and separately approved maintenance groups, RDS endpoint verification with trusted CA, and a separate reviewed service profile without local mysql.service dependency.

## Topology

    Approved client -> HTTPS IPv4:443 -> Nginx -> browser assets
                                              -> /api/ -> 127.0.0.1:8080 Java 21
                                                               -> 127.0.0.1:3306 MySQL
    Alternative -> encrypted Session Manager port forwarding -> 127.0.0.1:18443 Nginx

Use only one ingress mode. No public SSH, database, MySQL X, JVM, actuator or development server. Require IMDSv2, least-privilege management, encrypted volumes, security updates and separate OS users. Restrict 443 to approved operator addresses. Limit file, journal and database log retention. Build outside the instance. Test peak concurrent login, invoice review, startup and backup. Require 20% available memory at peak, no OOM events, persistent swap pressure or exhausted CPU credits. Monitor disk space and stop before 80% consumption. Use standard CPU credit mode where available on T instances.

## Offline preparation

From frontend/angular-app with existing locked dependencies, run:

    node_modules/.bin/ng build --configuration production,aws-staging --output-path <private-build-directory>
    node_modules/.bin/ng test --watch=false --include='src/app/core/staging-origin.spec.ts' --include='src/app/core/auth.spec.ts'

From the repository root run:

    python3 ops/aws-staging/check.py <private-build-directory>/browser

Publish only browser/ after verification. The normal browser entry, development server and server-side prerender entry remain unchanged. The separate staging browser bootstrap overrides API_ORIGIN with the current absolute HTTPS IPv4 origin or the exact forwarded loopback origin. No credentials in Angular. Never serve the Node bundle or environment files. Verify refresh on login, incident detail and Finance routes, MIME types, hydration, empty states and missing assets before acceptance.

## Operator-approved installation sequence

1. Approve the itemized estimate and duration. Configure available free usage alerts, credit expiry reminders, low actual and forecast budgets, and an independent timed shutdown. Limit IAM launch permissions to one approved region, instance type and bounded storage. Do not rely on alerts as a spending cap.
2. After provisioning authorization, install Java 21, Nginx and an explicitly pinned supported Oracle MySQL 8.4 LTS patch for the selected CPU. Verify distribution, package signing and availability before provisioning. Do not assume Ubuntu's default mysql-server version. Validate mysql-staging.cnf using the installed server's config validator before enabling. Verify TLS, UTC, InnoDB, FK enforcement, strict SQL modes and repeatable read.
3. Create a fresh resolveai_staging database. Keep admin on a protected local socket, a separate temporary schema-scoped migrator and resolveai_stage_app restricted to loopback. Never import workstation users, grants, evidence archives or signing keys. Use a separately reviewed staging identity bootstrap. Do not weaken DemoDatabaseGuard or redirect local test guards.
4. After migration approval, run a matching pinned Flyway release once with the approved immutable V1–V15 bytes. Check history and checksums, no pending versions, 23 tables including Flyway history, 42 FKs, 110 enforced checks, three roles and zero orphans. Test V7, V11 index replacement, V14/V15 constraints, locking behavior, audit rollback and conflicting decisions in isolation. Do not substitute unsupported diagnostic variables or disable restrictions. Stop on divergence.
5. Derive runtime grants from reviewed table operations. Require actual locking reads and state transitions, no schema-wide writes, IAM reads only, append-only assignment, audit and decision history. Keep approval disabled until an eligible independent Finance identity and scope have been verified. Configure its actual ID separately. No auto-assignment from local IDs.
6. Install the verified release under /opt/resolveai/current with api.jar and browser/. Root owns immutable releases. Only browser/ is readable by Nginx. Install the external application properties and systemd unit from ops/aws-staging. Use a dedicated non-login resolveai user. Keep /etc/resolveai/private root-only 0700, with separate 0600 credential files db-password and jwt-base64, no trailing newline. Generate independent random values locally on the instance, with at least 32 random bytes in canonical standard Base64 for JWT. Never put values in arguments, logs, shell history, Git or user data. Systemd LoadCredential supplies the application config tree. Keep migration and admin credentials out of that tree. Protect snapshots containing credentials and plan rotation after compromise.
7. Set only STAGING_ORIGIN in root-owned /etc/resolveai/staging.env. Match the exact HTTPS IP origin without trailing slash or http://127.0.0.1:18443 for the tunnel. Validate systemd-analyze verify, config-tree binding with synthetic secrets, memory limits and nginx -t on the target OS before starting. Remove the packaged default Nginx site from the staging server's enabled sites. Install resolveai-locations.conf as a snippet.
8. For occasional use prefer tunnel.conf only, no inbound rules. Use Session Manager remote port forwarding from local 18443 to instance 18443. Confirm the agent, plugin, restricted document access and available outbound connectivity. Do not expose the local forward beyond loopback. This is the only mode allowing local HTTP sign-in.
9. For direct access reserve one stable eligible public IPv4. Use challenge.conf alone on port 80, reachable for ACME HTTP-01. Only challenge files are served. Use Certbot 5.4+ certonly with --webroot -w /var/lib/letsencrypt --preferred-profile shortlived --ip-address <IPv4>. Validate first against ACME staging using separate certificate state, then obtain a trusted certificate. Render public-ip.conf.template with the exact verified IPv4, verify the certificate path, IP SAN and chain, and enable 443. Install the executable renew-hook.sh as a successful-renewal deploy hook. Check renewal at least twice daily, test a dry run and hook, alarm below 48 hours remaining. Disable direct access if renewal fails. After stops recheck expiration and address before opening 443. Never accept a certificate warning. Never offer sign-in on public HTTP.
10. Require separate activation authorization. Verify private actuator health, anonymous 401, wrong-role and foreign-resource denial, token destination, expiry, assignment checks, stale and mismatched approval denial, audit links and zero orphan relationships. Only use approved simulated fixtures. Verify a trusted connection externally and that other ports are closed. Keep manual checks separate.

## Backup, restoration and retirement

Before any upgrade and at the end of a session, exclude writers and DDL, capture schema, history, exact counts, ordered row fingerprints, all 42 relationships and audit links. Use a separate backup identity with verified read and metadata rights. Make a consistent single-transaction logical dump of the staging schema with a matching client, no tablespaces, no GTID purged, hex blobs and required object definitions. Do not copy system accounts. Require checked exit, complete dump, encrypted off-host copy, SHA-256 verification and restricted retention. A same-volume dump cannot recover host loss. Approve storage and restore cost separately.

Restore to a separate private, network-isolated MySQL instance using the same engine patch, a new UUID and no shared storage. Confirm target identity before import. Compare metadata, all counts, Flyway history, independently redumped rows, audit links and FK orphans. Measure recovery time. Preserve the original until acceptance. Roll back the executable only after confirming schema and permissions compatibility. Never overwrite the live database, clean or repair automatically.

At session end verify backup, stop application then MySQL cleanly and stop EC2. Confirm stopped state and check residual EBS, public address, snapshots, object storage and logs. Release an Elastic IP only after retiring its certificate and configuration. For final disposal verify recovery material and retention, obtain deletion approval and inventory remaining charges in every region. Preserve local environments throughout.
