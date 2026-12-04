import { Notice } from "../../design-system/components";

/** Friendly info message for a user who has no staff profile yet. Not an error. */
export function NoStaffProfileNotice({ school, feature }: { school: boolean; feature: string }) {
  const admin = school ? "school Admin" : "institution Admin";
  return (
    <Notice tone="info">
      <strong>No staff profile is linked to your account yet.</strong>{" "}
      Ask your {admin} to add you as staff. {feature} will show here after that.
    </Notice>
  );
}
