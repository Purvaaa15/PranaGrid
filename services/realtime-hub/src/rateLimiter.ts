export class SocketRateLimiter {
  private readonly buckets = new Map<string, number[]>();

  constructor(
    private readonly maxEvents: number = 60,
    private readonly windowMs: number = 10_000
  ) {}

  allow(socketId: string, now: number = Date.now()): boolean {
    const timestamps = this.buckets.get(socketId) ?? [];
    const fresh = timestamps.filter((ts) => now - ts < this.windowMs);
    if (fresh.length >= this.maxEvents) {
      this.buckets.set(socketId, fresh);
      return false;
    }
    fresh.push(now);
    this.buckets.set(socketId, fresh);
    return true;
  }

  remove(socketId: string): void {
    this.buckets.delete(socketId);
  }
}
