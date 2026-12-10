import { useEffect, useRef, useState } from 'react';

/** Calls `callback` every `delay` ms; pass null to pause. */
export function useInterval(callback: () => void, delay: number | null) {
  const saved = useRef(callback);
  useEffect(() => {
    saved.current = callback;
  }, [callback]);
  useEffect(() => {
    if (delay === null) return;
    const id = window.setInterval(() => saved.current(), delay);
    return () => window.clearInterval(id);
  }, [delay]);
}

/** Re-renders every `ms` so relative times ("2 minutes ago") stay fresh. */
export function useTick(ms = 30_000) {
  const [, setTick] = useState(0);
  useInterval(() => setTick((t) => t + 1), ms);
}

export function useDocumentTitle(title: string) {
  useEffect(() => {
    document.title = title ? `${title} · miniS3` : 'miniS3 · Deploy';
  }, [title]);
}
