export type Role = 'ADMIN' | 'TEACHER' | 'STUDENT' | 'PARENT';

export interface ApiResponse<T> {
  success: boolean;
  message?: string;
  data: T;
  timestamp: string;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface UserProfile {
  id: number;
  institutionId: number;
  institutionName: string;
  fullName: string;
  email: string;
  role: Role;
  emailVerified: boolean;
  mfaEnabled: boolean;
  mustChangePassword?: boolean;
  campusSetupCompleted?: boolean;
  demoMode?: boolean;
  studentId: number | null;
  teacherId: number | null;
  parentId: number | null;
}

export interface LoginResponse {
  user: UserProfile;
  mfaRequired: boolean;
  accessToken: string | null;
}

export type AttendanceStatus = 'PRESENT' | 'ABSENT' | 'LATE' | 'EXCUSED' | 'NOT_MARKED';
export type AttendanceMethod =
  | 'MANUAL'
  | 'EXCEL'
  | 'FACE_LIVE'
  | 'FACE_CLASSROOM_PHOTO'
  | 'FACE_REALTIME'
  | 'QR'
  | 'EXCUSE_APPROVED'
  | 'CORRECTION'
  | 'SESSION_FINALIZATION';

export interface LectureSession {
  id: number;
  classSectionId: number;
  classSectionName: string;
  subjectId: number;
  subjectCode: string;
  subjectName: string;
  teacherId: number;
  teacherName: string;
  classroomId: number | null;
  classroomCode: string | null;
  sessionDate: string;
  startTime: string;
  endTime: string;
  status: 'SCHEDULED' | 'OPEN' | 'CLOSED' | 'CANCELLED' | 'RESCHEDULED';
  sessionType: 'REGULAR' | 'SPECIAL';
  topic: string | null;
  openedAt: string | null;
  closedAt: string | null;
  checkInAvailable: boolean;
}

export interface TimetableSlot {
  id: number;
  classSectionId: number;
  classSectionName: string;
  subjectId: number;
  subjectCode: string;
  subjectName: string;
  teacherId: number;
  teacherName: string;
  classroomId: number | null;
  classroomCode: string | null;
  dayOfWeek: number;
  startTime: string;
  endTime: string;
  effectiveFrom: string;
  effectiveTo: string;
  active: boolean;
}

export interface AttendanceRecord {
  id: number | null;
  lectureSessionId: number;
  studentId: number;
  studentName: string;
  rollNumber: string;
  subjectId: number;
  subjectCode: string;
  subjectName: string;
  sessionDate: string;
  status: AttendanceStatus;
  method: AttendanceMethod | null;
  confidenceScore: number | null;
  remarks: string | null;
  markedAt: string | null;
}

export interface SubjectSummary {
  subjectId: number;
  subjectCode: string;
  subjectName: string;
  totalLectures: number;
  presentCount: number;
  lateCount: number;
  excusedCount: number;
  absentCount: number;
  percentage: number;
  requiredPercentage: number;
  belowThreshold: boolean;
  weightedAttended: number;
  remainingLectures: number;
}

export interface StudentAttendanceSummary {
  studentId: number;
  studentName: string;
  rollNumber: string;
  totalLectures: number;
  presentCount: number;
  lateCount: number;
  excusedCount: number;
  absentCount: number;
  overallPercentage: number;
  requiredPercentage: number;
  belowThreshold: boolean;
  subjects: SubjectSummary[];
  weightedAttended: number;
  remainingLectures: number;
  academicPlacement: { department: string; program: string | null; semester: string | null;
    section: string; academicYear: string | null } | null;
  semesterOptions: { id: number; name: string; academicYear: string }[];
}

export interface CalculatorResult {
  totalConducted: number;
  totalAttended: number;
  requiredPercentage: number;
  remainingScheduled: number;
  currentPercentage: number;
  consecutiveRequiredToReachTarget: number;
  maxCanMissWhileStayingAboveTarget: number;
  maxAchievablePercentage: number;
  targetMet: boolean;
  achievable: boolean;
  summaryMessage: string;
}

export interface PredictionResult {
  studentId: number;
  studentName: string;
  rollNumber: string;
  currentPercentage: number;
  projectedPercentage: number;
  riskLevel: 'LOW' | 'MODERATE' | 'HIGH' | 'CRITICAL';
  riskScore: number;
  methodology: string;
  riskFactors: string[];
  recommendations: string[];
  subjectRisks: Array<{
    subjectId: number;
    subjectCode: string;
    subjectName: string;
    currentPercentage: number;
    projectedPercentage: number;
    riskLevel: 'LOW' | 'MODERATE' | 'HIGH' | 'CRITICAL';
  }>;
}

export interface ExcuseRequest {
  id: number;
  studentId: number;
  studentName: string;
  rollNumber: string;
  lectureSessionId: number | null;
  subjectCode: string | null;
  startDate: string;
  endDate: string;
  category: 'MEDICAL' | 'FAMILY' | 'PERSONAL' | 'OFFICIAL_EVENT' | 'EMERGENCY' | 'OTHER';
  explanation: string;
  attachmentId: number | null;
  attachmentName: string | null;
  status: 'PENDING' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED' | 'ON_HOLD' | 'CLARIFICATION_REQUIRED' | 'WITHDRAWN';
  teacherComment: string | null;
  studentClarification: string | null;
  ocr: {
    extractedText: string;
    summary: string;
    suggestedCategory: string;
    extractedDates: string;
    duplicateHashMatch: boolean;
    dateInconsistencyFlag: boolean;
    missingInfoFlags: string;
    reviewNotes: string;
  } | null;
  createdAt: string;
  reviewedAt: string | null;
}

export interface DashboardAnalytics {
  totalStudents: number;
  totalTeachers: number;
  activeSessions: number;
  todayTotalMarked: number;
  todayPresentCount: number;
  overallAttendancePercentage: number;
  trend: Array<{ date: string; present: number; absent: number; late: number; excused: number; percentage: number }>;
  departmentPerformance: Array<{ departmentName: string; totalRecords: number; averagePercentage: number }>;
  methodUsage: Array<{ method: string; count: number }>;
}

export interface NotificationItem {
  id: number;
  category: string;
  title: string;
  message: string;
  linkUrl: string | null;
  read: boolean;
  createdAt: string;
}

export interface HolidayItem {
  id: number;
  holidayDate: string;
  title: string;
  description: string | null;
  holidayType: 'PUBLIC' | 'ACADEMIC' | 'EMERGENCY';
}

export interface AnnouncementItem {
  id: number;
  title: string;
  body: string;
  severity: 'INFO' | 'WARNING' | 'EMERGENCY';
  targetRole: string;
  createdAt: string;
}

export interface CorrectionItem {
  id: number;
  lectureSessionId: number;
  studentId: number;
  studentName: string;
  rollNumber: string;
  subjectCode: string;
  subjectName: string;
  sessionDate: string;
  requestedStatus: AttendanceStatus;
  reason: string;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  reviewComment: string | null;
  createdAt: string;
  reviewedAt: string | null;
}
