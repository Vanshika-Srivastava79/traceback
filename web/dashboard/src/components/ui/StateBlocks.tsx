import { AlertCircle, Inbox, Loader2 } from 'lucide-react';
import { Button } from './Button';

export function LoadingState({ message = 'Loading...' }: { message?: string }) {
  return (
    <div className="state-box" role="status" aria-live="polite">
      <Loader2 size={20} className="spin" aria-hidden="true" />
      <span>{message}</span>
    </div>
  );
}

export function EmptyState({
  title,
  description,
}: {
  title: string;
  description: string;
}) {
  return (
    <div className="state-box">
      <Inbox size={22} aria-hidden="true" />
      <strong style={{ color: 'var(--text-primary)' }}>{title}</strong>
      <span style={{ maxWidth: 420 }}>{description}</span>
    </div>
  );
}

export function ErrorState({
  message,
  onRetry,
}: {
  message: string;
  onRetry?: () => void;
}) {
  return (
    <div className="state-box" role="alert">
      <AlertCircle size={22} color="var(--status-open-text)" aria-hidden="true" />
      <strong style={{ color: 'var(--text-primary)' }}>Failed to load data</strong>
      <span>{message}</span>
      {onRetry && (
        <Button variant="secondary" onClick={onRetry}>
          Retry
        </Button>
      )}
    </div>
  );
}
