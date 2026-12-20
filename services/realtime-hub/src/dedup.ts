export class EventDeduplicator {
  private readonly seen = new Map<string, number>();

  constructor(
    private readonly maxSize: number = 10_000,
    private readonly ttlMs: number = 5 * 60_000
  ) {}

  /** Returns true if eventId was already processed within TTL; records it otherwise. */
  isDuplicate(eventId: string, now: number = Date.now()): boolean {
    const existing = this.seen.get(eventId);
    if (existing !== undefined && now - existing < this.ttlMs) {
      return true;
    }
    if (this.seen.size >= this.maxSize) {
      this.evictExpired(now);
      if (this.seen.size >= this.maxSize) {
        const oldest = this.seen.keys().next().value;
        if (oldest !== undefined) this.seen.delete(oldest);
      }
    }
    this.seen.set(eventId, now);
    return false;
  }

  private evictExpired(now: number): void {
    for (const [k, ts] of this.seen) {
      if (now - ts >= this.ttlMs) this.seen.delete(k);
    }
  }
}
