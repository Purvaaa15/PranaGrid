import { Collection, MongoClient } from "mongodb";
import type { IncidentLogEntry } from "./types";

export interface IncidentStore {
  append(entry: IncidentLogEntry): Promise<boolean>; // returns false if duplicate eventId
  listByCase(caseId: string, limit?: number): Promise<IncidentLogEntry[]>;
  close(): Promise<void>;
}

export class MongoIncidentStore implements IncidentStore {
  private readonly client: MongoClient;
  private col!: Collection<IncidentLogEntry>;

  constructor(mongoUri: string, private readonly dbName: string) {
    this.client = new MongoClient(mongoUri, { serverSelectionTimeoutMS: 5000 });
  }

  async connect(): Promise<void> {
    await this.client.connect();
    const db = this.client.db(this.dbName);
    this.col = db.collection<IncidentLogEntry>("incident_logs");
    await this.col.createIndex({ eventId: 1 }, { unique: true });
    await this.col.createIndex({ caseId: 1, createdAt: 1 });
  }

  async append(entry: IncidentLogEntry): Promise<boolean> {
    try {
      await this.col.insertOne(entry);
      return true;
    } catch (err: unknown) {
      if (typeof err === "object" && err !== null && "code" in err && (err as { code?: number }).code === 11000) {
        return false;
      }
      throw err;
    }
  }

  async listByCase(caseId: string, limit = 100): Promise<IncidentLogEntry[]> {
    return this.col
      .find({ caseId }, { projection: { _id: 0 } })
      .sort({ createdAt: 1 })
      .limit(Math.min(limit, 500))
      .toArray();
  }

  async close(): Promise<void> {
    await this.client.close();
  }
}

/** Lightweight in-memory fallback for standalone unit tests when MongoDB isn't running. */
export class MemoryIncidentStore implements IncidentStore {
  private readonly entries: IncidentLogEntry[] = [];
  private readonly seenIds = new Set<string>();

  async append(entry: IncidentLogEntry): Promise<boolean> {
    if (this.seenIds.has(entry.eventId)) return false;
    this.seenIds.add(entry.eventId);
    this.entries.push(entry);
    return true;
  }

  async listByCase(caseId: string, limit = 100): Promise<IncidentLogEntry[]> {
    return this.entries
      .filter((e) => e.caseId === caseId)
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt))
      .slice(-Math.min(limit, 500));
  }

  async close(): Promise<void> {}
}
