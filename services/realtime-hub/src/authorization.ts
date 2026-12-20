import type { AuthUser } from "./types";

const ROOM_PATTERN = /^room:(case|hospital|ambulance|traffic)_([A-Za-z0-9._-]+)$/;

export function parseRoom(room: string): { kind: string; id: string } | null {
  const m = ROOM_PATTERN.exec(room.trim());
  if (!m) return null;
  return { kind: m[1], id: m[2] };
}

/**
 * Strict role-based room authorization.
 * Prevents unauthorized sockets from subscribing to other hospitals' cases or ambulances.
 */
export function canJoinRoom(user: AuthUser, room: string): { allowed: boolean; reason?: string } {
  const parsed = parseRoom(room);
  if (!parsed) {
    return { allowed: false, reason: "Invalid room format. Expected room:{case|hospital|ambulance|traffic}_{id}" };
  }

  // Super admins and compliance auditors have platform-wide read/oversight access
  if (user.role === "SUPER_ADMIN" || user.role === "COMPLIANCE_AUDITOR") {
    return { allowed: true };
  }

  switch (parsed.kind) {
    case "case": {
      if (user.allowedCaseIds && user.allowedCaseIds.length > 0 && !user.allowedCaseIds.includes(parsed.id)) {
        return { allowed: false, reason: `User not authorized for case ${parsed.id}` };
      }
      if (
        user.role === "HOSPITAL_COORDINATOR" ||
        user.role === "TRANSPLANT_SURGEON" ||
        user.role === "AMBULANCE_PARAMEDIC" ||
        user.role === "TRAFFIC_OPERATOR"
      ) {
        return { allowed: true };
      }
      return { allowed: false, reason: "Role cannot join case rooms" };
    }
    case "hospital": {
      if (user.role !== "HOSPITAL_COORDINATOR" && user.role !== "TRANSPLANT_SURGEON") {
        return { allowed: false, reason: "Role cannot join hospital rooms" };
      }
      if (user.hospitalId && user.hospitalId !== parsed.id) {
        return { allowed: false, reason: `Hospital tenant mismatch for ${parsed.id}` };
      }
      return { allowed: true };
    }
    case "ambulance": {
      if (user.role !== "AMBULANCE_PARAMEDIC" && user.role !== "HOSPITAL_COORDINATOR" && user.role !== "TRAFFIC_OPERATOR") {
        return { allowed: false, reason: "Role cannot join ambulance rooms" };
      }
      if (user.role === "AMBULANCE_PARAMEDIC" && user.ambulanceId && user.ambulanceId !== parsed.id) {
        return { allowed: false, reason: `Paramedic cannot subscribe to ambulance ${parsed.id}` };
      }
      return { allowed: true };
    }
    case "traffic": {
      if (user.role !== "TRAFFIC_OPERATOR") {
        return { allowed: false, reason: "Only TRAFFIC_OPERATOR or SUPER_ADMIN can join traffic region rooms" };
      }
      if (user.regionId && user.regionId !== parsed.id) {
        return { allowed: false, reason: `Region mismatch for ${parsed.id}` };
      }
      return { allowed: true };
    }
    default:
      return { allowed: false, reason: "Unsupported room kind" };
  }
}
