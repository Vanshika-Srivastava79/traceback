import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { AppRoutes } from '../App';
import type { IncidentResponse, InvestigationResponse, PagedIncidentResponse } from '../types/api';

const SAMPLE_INCIDENT: IncidentResponse = {
  id: '11111111-1111-1111-1111-111111111111',
  service: 'demo-shop',
  kind: 'ERROR_RATE',
  status: 'OPEN',
  severity: 'CRITICAL',
  openedAt: '2026-12-10T00:00:00Z',
  closedAt: null,
  baselineMean: 0.01,
  baselineStd: 0.005,
  observedValue: 0.42,
};

const SAMPLE_PAGE: PagedIncidentResponse = {
  items: [SAMPLE_INCIDENT],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

const SAMPLE_INVESTIGATION: InvestigationResponse = {
  id: '22222222-2222-2222-2222-222222222222',
  incidentId: SAMPLE_INCIDENT.id,
  createdAt: '2026-12-10T00:05:00Z',
  cause: 'Payment gateway timeout spike',
  explanation: 'Error logs show HTTP 504 timeouts from the payment processor.',
  evidence: [
    {
      type: 'LOG_PATTERN',
      ref: 'pat-1',
      note: 'Payment gateway timeout after 3000ms',
    },
  ],
  fix: 'Check payment gateway availability and circuit breaker thresholds.',
  confidence: 'HIGH',
  unsure: false,
  model: 'gemini-2.5-flash',
  cached: true,
};

function renderWithRouter(initialPath = '/') {
  return render(
    <MemoryRouter initialEntries={[initialPath]}>
      <AuthProvider>
        <AppRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
}

function mockFetchSequence(
  handler: (url: string, init?: RequestInit) => Response | Promise<Response>,
) {
  return vi.spyOn(globalThis, 'fetch').mockImplementation((input, init) => {
    const url = typeof input === 'string' ? input : input.toString();
    return Promise.resolve(handler(url, init));
  });
}

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('TraceBack Dashboard', () => {
  it('shows validation and 401 errors on login, then authenticates without storing password', async () => {
    const storageSpy = vi.spyOn(Storage.prototype, 'setItem');
    const fetchMock = mockFetchSequence((url) => {
      if (url.includes('size=1')) {
        return jsonResponse({ status: 401, message: 'Unauthorized' }, 401);
      }
      return jsonResponse(SAMPLE_PAGE);
    });

    renderWithRouter('/');

    fireEvent.click(screen.getByRole('button', { name: /sign in/i }));
    expect(await screen.findByText(/enter both username and password/i)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/username/i), { target: { value: 'admin' } });
    fireEvent.change(screen.getByLabelText(/password/i), { target: { value: 'wrong' } });
    fireEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText(/invalid username or password/i)).toBeInTheDocument();

    fetchMock.mockImplementation((input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url.includes('/api/v1/incidents')) {
        return Promise.resolve(jsonResponse(SAMPLE_PAGE));
      }
      return Promise.resolve(jsonResponse({}, 404));
    });

    fireEvent.change(screen.getByLabelText(/password/i), { target: { value: 'secret' } });
    fireEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByRole('heading', { name: 'Overview' })).toBeInTheDocument();
    expect((await screen.findAllByText('demo-shop')).length).toBeGreaterThan(0);
    expect(storageSpy).not.toHaveBeenCalled();
  });

  it('lists incidents with filters and handles error state', async () => {
    let failNext = false;
    const fetchMock = mockFetchSequence((url) => {
      if (failNext) {
        return jsonResponse({ status: 500, message: 'Server error' }, 500);
      }
      if (url.includes('status=CLOSED')) {
        return jsonResponse({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
      }
      return jsonResponse(SAMPLE_PAGE);
    });

    renderWithRouter('/incidents');
    fireEvent.change(screen.getByLabelText(/username/i), { target: { value: 'admin' } });
    fireEvent.change(screen.getByLabelText(/password/i), { target: { value: 'secret' } });
    fireEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText('11111111')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/filter by status/i), { target: { value: 'CLOSED' } });
    expect(await screen.findByText(/no matching incidents/i)).toBeInTheDocument();

    failNext = true;
    fireEvent.click(screen.getByRole('button', { name: /refresh/i }));
    expect(await screen.findByText(/failed to load data/i)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalled();
  });

  it('renders incident detail without auto-investigating and runs manual AI investigation on click', async () => {
    const fetchMock = mockFetchSequence((url, init) => {
      if (url.endsWith(`/api/v1/incidents/${SAMPLE_INCIDENT.id}`) && init?.method === 'GET') {
        return jsonResponse(SAMPLE_INCIDENT);
      }
      if (
        url.endsWith(`/api/v1/incidents/${SAMPLE_INCIDENT.id}/investigate`) &&
        init?.method === 'POST'
      ) {
        return jsonResponse(SAMPLE_INVESTIGATION);
      }
      return jsonResponse(SAMPLE_PAGE);
    });

    renderWithRouter(`/incidents/${SAMPLE_INCIDENT.id}`);
    fireEvent.change(screen.getByLabelText(/username/i), { target: { value: 'admin' } });
    fireEvent.change(screen.getByLabelText(/password/i), { target: { value: 'secret' } });
    fireEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText(/42\.00%/)).toBeInTheDocument();
    // Must not auto-call /investigate on load
    expect(
      fetchMock.mock.calls.some(([u]) => String(u).includes('/investigate')),
    ).toBe(false);

    fireEvent.click(screen.getByRole('button', { name: /run ai investigation/i }));

    await waitFor(() => {
      expect(screen.getByText('Payment gateway timeout spike')).toBeInTheDocument();
    });
    expect(screen.getByText('CACHED')).toBeInTheDocument();
    expect(screen.getByText('gemini-2.5-flash')).toBeInTheDocument();
    expect(screen.getByText('pat-1')).toBeInTheDocument();
    expect(screen.getByText(/advisory output only/i)).toBeInTheDocument();
  });
});
