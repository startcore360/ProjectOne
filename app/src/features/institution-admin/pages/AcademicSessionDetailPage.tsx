import { useCallback, useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { getAcademicSessionDetail, setCurrentAcademicSession } from "../api/academicHierarchyApi";
import { Button, Notice } from "../../../design-system/components";
import { DetailFrame } from "./DetailPageFrame";
import { getApiErrorMessage } from "../../../services/apiHelper";

export default function AcademicSessionDetailPage() {
  const { institutionId, academicSessionId } = useParams<{
    institutionId: string;
    academicSessionId: string;
  }>();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [revision, setRevision] = useState(0);
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; text: string } | null>(
    null,
  );

  const load = useCallback(() => {
    if (!tenantId) return Promise.reject(new Error("Tenant context is unavailable"));
    if (!institutionId) return Promise.reject(new Error("Missing institution identifier"));
    if (!academicSessionId) return Promise.reject(new Error("Missing academic session identifier"));
    return getAcademicSessionDetail(tenantId, institutionId, academicSessionId);
  }, [tenantId, institutionId, academicSessionId]);

  const makeCurrent = async () => {
    if (!tenantId || !institutionId || !academicSessionId) return;
    setSaving(true);
    setFeedback(null);
    try {
      await setCurrentAcademicSession(tenantId, institutionId, academicSessionId);
      setFeedback({ tone: "success", text: "This academic session is now current." });
      setRevision((value) => value + 1);
    } catch (cause) {
      setFeedback({
        tone: "danger",
        text: getApiErrorMessage(cause) || "Unable to set current academic session.",
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      {feedback && <Notice tone={feedback.tone}>{feedback.text}</Notice>}
      <DetailFrame
        key={revision}
        actions={
          <Button
            onClick={() => void makeCurrent()}
            busy={saving}
            disabled={!tenantId || !institutionId || !academicSessionId}
          >
            Make current academic session
          </Button>
        }
        title="Academic session details"
        description="See the name, dates and status of this academic session."
        backTo="/admin/setup/calendar-events"
        backLabel="Academic calendar"
        load={load}
        fields={[
          "academicSessionId",
          "sessionLabel",
          "academicYear",
          "startDate",
          "endDate",
          "status",
          "current",
          "institutionId",
          "rowVersion",
        ]}
      />
    </>
  );
}
