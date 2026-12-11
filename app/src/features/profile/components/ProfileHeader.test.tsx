import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { ProfileResponse } from "../api/profileService";
import { ProfileHeader } from "./ProfileHeader";

const profile: ProfileResponse = {
  tenantId: "tenant-1",
  userAccountId: "user-1",
  userType: "STAFF",
  platformUserId: null,
  platformRole: null,
  displayName: "Jordan Lee",
  email: "jordan@example.edu",
  mobile: null,
  photoUrl: null,
};

describe("ProfileHeader", () => {
  it("exposes the photo upload action with an accessible name", () => {
    render(
      <ProfileHeader
        profile={profile}
        isPlatform={false}
        photoLoading={false}
        photoObjectUrl={null}
        photoUploading={false}
        photoSuccess={false}
        photoError={null}
        onPhotoSelected={vi.fn()}
      />,
    );

    expect(screen.getByRole("button", { name: "Add photo" })).toBeInTheDocument();
    const fileInput = document.getElementById("profile-photo-input") as HTMLInputElement;
    expect(fileInput.accept).toBe("image/jpeg,image/png");
    expect(fileInput.tabIndex).toBe(-1);
  });
});
