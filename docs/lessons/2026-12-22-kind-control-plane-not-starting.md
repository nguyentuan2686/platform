# kind control plane did not start, so a merged PR was not deployed

- Date: 2026-12-22
- Tags: infra

## Symptom
Run 50940829461 (ci on main, dce55e76): job `k8s-e2e` failed in step "Create kind cluster". `ci-gate` went red, so CD
had nothing to deploy and prod stayed on the previous version. The PR's own checks had been green.

## Root cause
`kubeadm init` failed in phase `wait-control-plane`: the API server refused connections on port 6443. This happens
before any of our images or manifests are used, and the commit changed nothing under `deploy`, `.github` or `scripts`.
Why the API server did not start is unknown: kind deletes the node on failure, so its logs are lost.

## Fix
`gh run rerun <id> --failed`; no code change.

## How to catch earlier
A merge is not a deploy: check the ci run on main, not only the PR. If this happens again, create the cluster with
`--retain` and add `kind export logs` to the diagnostics step, so the reason is kept.

## Escalation
none
