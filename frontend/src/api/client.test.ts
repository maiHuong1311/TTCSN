import { beforeEach, afterEach, describe, it, expect, vi } from 'vitest';
import { request, ApiError } from './client';
import { fetchBehavior, fetchReport } from './admin';
import { useAuthStore } from '../stores/authStore';
beforeEach(() => useAuthStore.setState({ token: 'test-token' }));
afterEach(() => vi.unstubAllGlobals());
describe('API client', () => {
  it('lets the browser set multipart boundaries while retaining authentication', async () => {
    const fetch = vi
      .fn()
      .mockResolvedValue(new Response(JSON.stringify({ imageUrl: '/api/images/test.png' })));
    vi.stubGlobal('fetch', fetch);
    const data = new FormData();
    data.append('file', new File(['image'], 'photo.png', { type: 'image/png' }));
    await request('/admin/product-images', { method: 'POST', body: data });
    expect(fetch.mock.calls[0][1].body).toBe(data);
    expect(fetch.mock.calls[0][1].headers).not.toHaveProperty('Content-Type');
    expect(fetch.mock.calls[0][1].headers.Authorization).toBe('Bearer test-token');
  });
  it('sends the Bearer token and handles an empty response', async () => {
    const fetch = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal('fetch', fetch);
    await request('/cart/items/1', { method: 'DELETE' });
    expect(fetch.mock.calls[0][1].headers.Authorization).toBe('Bearer test-token');
  });
  it('sends the current Admin Bearer token to both statistics endpoints', async () => {
    const fetch = vi.fn().mockImplementation(() => Promise.resolve(new Response('{}')));
    vi.stubGlobal('fetch', fetch);
    await Promise.all([fetchReport(), fetchBehavior()]);
    for (const path of ['/api/admin/reports', '/api/admin/behavior']) {
      expect(fetch).toHaveBeenCalledWith(path, expect.objectContaining({
        headers: expect.objectContaining({ Authorization: 'Bearer test-token' }),
      }));
    }
  });

  it('keeps a new Admin session when a previous session receives a late 401', async () => {
    let respond!: (value: Response) => void;
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>((resolve) => { respond = resolve; })));
    const oldRequest = request('/orders');
    useAuthStore.setState({ token: 'new-admin-token' });
    respond(new Response('{"detail":"Expired"}', { status: 401 }));
    await expect(oldRequest).rejects.toMatchObject({ status: 401 });
    expect(useAuthStore.getState().token).toBe('new-admin-token');
  });

  it('logs out on 401 and exposes field validation details', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ detail: 'Expired', errors: { email: 'Invalid' } }), {
          status: 401,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
      ),
    );
    try {
      await request('/auth/me');
      expect.fail('Should reject');
    } catch (e) {
      expect(e).toBeInstanceOf(ApiError);
      expect((e as ApiError).errors.email).toBe('Invalid');
    }
    expect(useAuthStore.getState().token).toBeNull();
  });
});
