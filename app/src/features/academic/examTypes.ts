/** Rows the exam endpoints return (`/api/tenants/{t}/academic/exams/...`). */
export type ExamRoom = { room_id: string; room_number: string };

export type ExamCycleRow = {
  exam_cycle_id: string;
  academic_session_id?: string;
  cycle_name: string;
  cycle_type: string;
  start_date: string;
  end_date: string;
  status: string;
  row_version?: number;
  paper_count?: number;
  /** Standalone schools: the Principal approves the timetable before marks can be entered. */
  approval_required?: boolean;
  /** Set only while a rejected timetable is back in Draft. */
  sent_back_reason?: string | null;
  sent_back_by?: string | null;
  sent_back_at?: string | null;
};

export type ExamInvigilator = {
  staff_user_id: string;
  full_name: string;
  account_status?: string | null;
};

export type ExamPaperRow = {
  exam_schedule_id: string;
  exam_date: string;
  start_time: string;
  end_time: string;
  course_offering_id: string;
  room_id: string | null;
  max_marks?: number;
  pass_marks?: number;
  row_version?: number;
  invigilators?: ExamInvigilator[];
};
