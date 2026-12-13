import { useCallback, useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { useFeedback } from "../../../hooks";
import {
  Button,
  EmptyState,
  ErrorState,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import MedicalExemptionModal from "../components/MedicalExemptionModal";

type Enrollment = {
  enrollment_id: string;
  institution_id: string;
  academic_year: string;
  section_name: string;
  student_name?: string | null;
  class_name?: string | null;
};

export default function StudentMedicalExemptionPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  // A parent submits for their child, so the wording must not say "you were absent" (QA-083).
  const isParent = useAppSelector((s) => s.auth.user?.userType === "GUARDIAN");
  const toast = useFeedback();
  const [enrollments, setEnrollments] = useState<Enrollment[]>([]);
  const [selected, setSelected] = useState("");
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");
  const [modalOpen, setModalOpen] = useState(false);

  const load = useCallback(() => {
    if (!tenantId) return () => undefined;
    let active = true;
    api
      .get<Enrollment[]>(
        "/api/tenants/" + tenantId + "/attendance/medical-exemptions/my-enrollments",
      )
      .then((response) => {
        if (!active) return;
        setEnrollments(response.data);
        if (response.data.length) setSelected(response.data[0].enrollment_id);
      })
      .catch((e: unknown) => {
        if (active) setError(getApiErrorMessage(e));
      })
      .finally(() => {
        if (active) setBusy(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId]);

  useEffect(() => load(), [load]);

  const enrollment = enrollments.find((item) => item.enrollment_id === selected);
  return (
    <div className="app-page">
      <PageHeader
        title="Medical attendance exemption"
        description={
          isParent
            ? "Submit a doctor’s certificate for a period when your child was absent. Once approved, the exemption is counted in your child’s adjusted attendance percentage."
            : "Submit a doctor’s certificate for a period when you were absent. Once approved, the exemption is counted in your adjusted attendance percentage."
        }
      />
      {!tenantId || busy ? (
        <SkeletonCard />
      ) : error ? (
        <ErrorState
          title="Your enrolments could not be loaded"
          message={error}
          action={
            <Button
              variant="secondary"
              onClick={() => {
                // A retry shows the loading state again; the first load starts in it.
                setBusy(true);
                setError("");
                load();
              }}
            >
              Try again
            </Button>
          }
        />
      ) : enrollments.length === 0 ? (
        <EmptyState
          icon="calendar"
          title="No active enrolments"
          description={
            isParent
              ? "No active enrolment was found for your child. Contact the school if this looks wrong."
              : "Your account has no active enrolment to request an exemption for. Contact your institution if this looks wrong."
          }
        />
      ) : (
        <Panel
          title="Request an exemption"
          description="Choose the enrolment the absence belongs to."
        >
          <div className="app-form">
            <SelectField
              id="medical-enrolment"
              label="Enrolment"
              value={selected}
              onChange={(e) => setSelected(e.target.value)}
            >
              {enrollments.map((item) => (
                <option key={item.enrollment_id} value={item.enrollment_id}>
                  {[item.student_name, item.class_name ? `${item.class_name} - ${item.section_name}` : item.section_name, item.academic_year].filter(Boolean).join(" · ")}
                </option>
              ))}
            </SelectField>
            <div className="app-inline-actions">
              <Button type="button" disabled={!enrollment} onClick={() => setModalOpen(true)}>
                Request medical exemption
              </Button>
            </div>
          </div>
        </Panel>
      )}
      {modalOpen && enrollment && tenantId && (
        <MedicalExemptionModal
          tenantId={tenantId}
          institutionId={enrollment.institution_id}
          enrollmentId={enrollment.enrollment_id}
          onClose={() => setModalOpen(false)}
          onSubmitted={() => toast.success("Your medical exemption request was sent for review.")}
        />
      )}
    </div>
  );
}
