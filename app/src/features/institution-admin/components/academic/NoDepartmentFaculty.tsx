import { Link } from "react-router-dom";
import { Notice } from "../../../../design-system/components";

/** Shown in place of an empty faculty list (HOD and mentor dialogs), with where to fix it. */
export function NoDepartmentFaculty() {
  return (
    <Notice tone="warning">
      No faculty are posted to this department yet. Add staff and post them to the department first.{" "}
      <Link to="/admin/staff">Go to the staff page</Link>
    </Notice>
  );
}
