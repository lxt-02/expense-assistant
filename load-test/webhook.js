// NFR-01: 20 events per second, 95% answered within 500 ms.
// Start the application with ZALO_MODE=webhook, then:
//   k6 run -e SECRET=<webhook secret> load-test/webhook.js
import http from 'k6/http';
import { check } from 'k6';

export const options = {
  scenarios: {
    webhook: { executor: 'constant-arrival-rate', rate: 20, timeUnit: '1s', duration: '1m', preAllocatedVUs: 20 },
  },
  thresholds: {
    http_req_duration: ['p(95)<500'],
    checks: ['rate==1.0'],
  },
};

export default function () {
  const sender = `load-test-${__VU}`;
  const response = http.post(
    `${__ENV.URL || 'http://localhost:8080'}/webhooks/zalo`,
    JSON.stringify({
      event_name: 'message.text.received',
      message: {
        from: { id: sender, is_bot: false },
        chat: { id: sender, chat_type: 'PRIVATE' },
        text: 'ăn trưa 45k',
        message_id: `${Date.now()}-${__VU}-${__ITER}`,
        date: Date.now(),
      },
    }),
    { headers: { 'Content-Type': 'application/json', 'X-Bot-Api-Secret-Token': __ENV.SECRET } },
  );
  check(response, { 'status is 200': (r) => r.status === 200 });
}
