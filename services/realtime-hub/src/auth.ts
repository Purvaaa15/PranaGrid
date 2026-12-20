import jwt from "jsonwebtoken";
import type { AuthUser, Role } from "./types";

const VALID_ROLES = new Set<Role>([
  "SUPER_ADMIN",
  "HOSPITAL_COORDINATOR",
  "TRANSPLANT_SURGEON",
  "AMBULANCE_PARAMEDIC",
  "TRAFFIC_OPERATOR",
  "COMPLIANCE_AUDITOR",
]);

export function verifyToken(token: string, secret: string, issuer: string): AuthUser {
  const decoded = jwt.verify(token, secret, { issuer }) as Record<string, unknown>;
  const role = String(decoded.role ?? "") as Role;
  if (!VALID_ROLES.has(role)) {
    throw new Error(`Invalid JWT role: ${role}`);
  }
  const userId = String(decoded.sub ?? "");
  const email = String(decoded.email ?? "");
  if (!userId || !email) {
    throw new Error("JWT missing required sub/email claims");
  }
  return {
    userId,
    email,
    role,
    hospitalId: decoded.hospitalId ? String(decoded.hospitalId) : null,
    ambulanceId: decoded.ambulanceId ? String(decoded.ambulanceId) : null,
    regionId: decoded.regionId ? String(decoded.regionId) : null,
    allowedCaseIds: Array.isArray(decoded.allowedCaseIds)
      ? decoded.allowedCaseIds.map(String)
      : undefined,
  };
}
