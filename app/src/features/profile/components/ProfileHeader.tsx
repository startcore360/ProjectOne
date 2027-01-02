import { useRef, type ChangeEvent } from "react";
import { Badge, Button } from "../../../design-system/components";
import type { ProfileResponse } from "../api/profileService";
import { CameraIcon } from "./ProfileIcons";
import { initialsFor, roleLabel } from "./profileFormatting";

export interface ProfileHeaderProps {
  profile: ProfileResponse;
  isPlatform: boolean;
  photoLoading: boolean;
  photoObjectUrl: string | null;
  photoUploading: boolean;
  photoSuccess: boolean;
  photoError: string | null;
  onPhotoSelected: (e: ChangeEvent<HTMLInputElement>) => void;
  // The signed-in tenant user's assigned role name (e.g. "School admin"), from the auth store.
  activeRoleName?: string | null;
}

// Identity banner at the top of "My profile": who you are, how you sign in, what you hold.
// Photo upload is for tenant accounts only - the backend has no photo store for platform users.
export function ProfileHeader({
  profile,
  isPlatform,
  photoLoading,
  photoObjectUrl,
  photoUploading,
  photoSuccess,
  photoError,
  onPhotoSelected,
  activeRoleName = null,
}: ProfileHeaderProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);

  return (
    <section className="app-profile-hero" aria-labelledby="profile-name">
      <div className="app-profile-hero__avatar-wrap">
        {photoLoading ? (
          <span className="app-profile-hero__avatar app-profile-hero__avatar--loading" aria-hidden="true" />
        ) : photoObjectUrl && !isPlatform ? (
          // Once a photo exists the photo itself is the "change photo" control: no badge sits on
          // top of it, and the camera hint appears only on hover / keyboard focus.
          <button
            type="button"
            className="app-profile-hero__avatar-btn"
            onClick={() => fileInputRef.current?.click()}
            disabled={photoUploading}
            aria-label="Change photo"
            title="Change photo (JPEG or PNG, up to 2 MB)"
          >
            <img className="app-profile-hero__avatar" src={photoObjectUrl} alt="" />
            <span className="app-profile-hero__avatar-hint" aria-hidden="true">
              <CameraIcon />
            </span>
          </button>
        ) : photoObjectUrl ? (
          <img className="app-profile-hero__avatar" src={photoObjectUrl} alt="" />
        ) : (
          <span className="app-profile-hero__avatar" aria-hidden="true">
            {initialsFor(profile.displayName)}
          </span>
        )}
        {!isPlatform && (
          <input
            ref={fileInputRef}
            id="profile-photo-input"
            type="file"
            accept="image/jpeg,image/png"
            tabIndex={-1}
            aria-hidden="true"
            className="app-file-input"
            onChange={onPhotoSelected}
          />
        )}
        {!isPlatform && !photoObjectUrl && !photoLoading && (
          <Button
            type="button"
            variant="tertiary"
            size="sm"
            className="app-profile-hero__photo-btn"
            onClick={() => fileInputRef.current?.click()}
            disabled={photoUploading}
            aria-label="Add photo"
            title="Add photo (JPEG or PNG, up to 2 MB)"
          >
            <CameraIcon />
          </Button>
        )}
      </div>

      <div className="app-profile-hero__identity">
        <p className="app-profile-hero__kicker">{isPlatform ? "Platform account" : "Your account"}</p>
        <h2 id="profile-name" className="app-profile-hero__name">{profile.displayName}</h2>
        <p className="app-profile-hero__email">{profile.email}</p>
        <div className="app-profile-hero__chips">
          <Badge tone="info">{roleLabel(profile, activeRoleName)}</Badge>
          <Badge tone="neutral">{isPlatform ? "Platform account" : "Institution account"}</Badge>
        </div>
        {photoUploading && <p className="app-hint" role="status">Uploading your photo…</p>}
        {photoSuccess && (
          <p className="app-status-text app-status-text--success" role="status">Your photo has been updated.</p>
        )}
        {photoError && (
          <p className="app-status-text app-status-text--error" role="alert">{photoError}</p>
        )}
      </div>
    </section>
  );
}
