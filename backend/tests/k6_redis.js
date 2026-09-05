import http from "k6/http";
import { check, sleep } from "k6";

// Stress the intake + feed + health paths. Canonical load is 50 VUs / 30s;
// bounded runs use --vus/--duration flags to protect the live demo DB
// (every POST persists by append-only design).
// Run: k6 run tests/k6_redis.js
// Bounded: k6 run --vus 10 --duration 15s tests/k6_redis.js
export const options = {
  vus: 50,
  duration: "30s",
  thresholds: {
    http_req_duration: ["p(95)<100"],
    http_req_failed: ["rate<0.01"],
  },
};

export default function () {
  const id = `k6-${__VU}-${__ITER}`;
  const res = http.post(
    "http://localhost:8000/api/v1/challenges",
    JSON.stringify({
      client_request_id: id,
      title: "k6 stress Bokaro air hard",
      category: "governance",
      lat: 23.66,
      lon: 85.95,
    }),
    { headers: { "Content-Type": "application/json", "Idempotency-Key": id } },
  );
  check(res, {
    202: (r) => r.status === 202,
    "p95<100": (r) => r.timings.duration < 100,
  });
  http.get("http://localhost:8000/api/v1/marketplace?status=verified&limit=20");
  http.get("http://localhost:8000/healthz");
  sleep(0.5);
}
