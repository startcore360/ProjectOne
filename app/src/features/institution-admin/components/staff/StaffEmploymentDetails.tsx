import type { StaffProfile } from "../../api/staffService";

export function StaffEmploymentDetails({ staff }: { staff: StaffProfile }) {
  const employmentType =
    staff.employmentType
      ?.replaceAll("_", " ")
      .toLowerCase()
      .replace(/\b\w/g, (c) => c.toUpperCase()) || "Not provided";
  const staffCategory =
    staff.staffCategory
      ?.replaceAll("_", " ")
      .toLowerCase()
      .replace(/\b\w/g, (c) => c.toUpperCase()) || "Set the staff category first";
  return (
    <div className="app-form-grid" aria-label="Employment details">
      <div>
        <strong>Employment type</strong>
        <p>{employmentType}</p>
      </div>
      <div>
        <strong>Staff leave category</strong>
        <p>{staffCategory}</p>
      </div>
      <div>
        <strong>Qualification</strong>
        <p>{staff.qualification || "Not provided"}</p>
      </div>
      <div>
        <strong>Experience (years)</strong>
        <p>{staff.experienceYears ?? "Not provided"}</p>
      </div>
    </div>
  );
}
