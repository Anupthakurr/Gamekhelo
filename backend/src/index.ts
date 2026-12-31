import { DuelArenaCoordinator, type Env } from './coordinator';

export { DuelArenaCoordinator };

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === 'OPTIONS') {
      return new Response(null, {
        status: 204,
        headers: {
          'Access-Control-Allow-Origin': '*',
          'Access-Control-Allow-Methods': 'GET,POST,PATCH,DELETE,OPTIONS',
          'Access-Control-Allow-Headers': 'Authorization,Content-Type',
        },
      });
    }

    if (url.pathname === '/api/health' && env.ONLINE_ENABLED === 'false') {
      return new Response(
        JSON.stringify({ status: 'unavailable', message: 'Online play is temporarily unavailable' }),
        { status: 503, headers: { 'Content-Type': 'application/json' } },
      );
    }

    // Single coordinator Durable Object instance for the small ₹0 pilot.
    const id = env.COORDINATOR.idFromName('global-pilot');
    const stub = env.COORDINATOR.get(id);
    const resp = await stub.fetch(request);

    // Do not modify WebSocket 101 upgrade responses.
    if (resp.status === 101) return resp;

    const headers = new Headers(resp.headers);
    headers.set('X-Content-Type-Options', 'nosniff');
    headers.set('Referrer-Policy', 'no-referrer');
    return new Response(resp.body, { status: resp.status, headers });
  },
};
