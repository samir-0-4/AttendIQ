import { api, unwrap } from '../../services/api';
import type { PageResponse, Role } from '../../types/api';

export type PersonRole = Exclude<Role, 'ADMIN'>;
export type ActivationMethod = 'EMAIL_INVITATION' | 'TEMPORARY_PASSWORD';
export type AccountStatus = 'ACTIVE' | 'PENDING' | 'TEMPORARY' | 'DISABLED' | 'ARCHIVED';
export type EmploymentStatus = 'ACTIVE' | 'ON_LEAVE' | 'FORMER';
export type EnrollmentStatus = 'ACTIVE' | 'INACTIVE' | 'GRADUATED';
export type AccessAction = 'RESEND_INVITATION' | 'RESET_ACCESS' | 'REVOKE_SESSIONS' | 'UNLOCK' | 'ENABLE' | 'DISABLE' | 'ARCHIVE' | 'VERIFY_MEMBERSHIP';

export interface Person {
  id: number;
  profileId: number | null;
  role: PersonRole;
  fullName: string;
  email: string;
  phone: string | null;
  status: AccountStatus;
  membershipReviewStatus: 'VERIFIED' | 'REVIEW_REQUIRED';
  locked: boolean;
  emailVerified: boolean;
  createdAt: string;
  identifier: string | null;
  departmentId: number | null;
  departmentName: string | null;
  designation: string | null;
  employmentStatus: EmploymentStatus | null;
  studentManagementAllowed: boolean;
  admissionNumber: string | null;
  admissionDate: string | null;
  enrollmentStatus: EnrollmentStatus | null;
  sections: { id: number; name: string; course: string | null; semester: string | null; academicYear: string | null }[];
  occupation: string | null;
}

export interface ProvisionedCredentials {
  institution: string;
  role: PersonRole;
  loginEmail: string;
  temporaryPassword: string;
  loginUrl: string;
}

export interface ProvisioningResult { account: Person; credentials: ProvisionedCredentials | null }
export interface Capabilities { mailConfigured: boolean; canManageStudents: boolean }
export interface AcademicDepartment { id: number; name: string; archived: boolean }
export interface AcademicSection {
  id: number;
  name: string;
  departmentId: number;
  departmentName: string;
  courseName: string | null;
  semesterName: string | null;
  academicYearName: string | null;
  archived: boolean;
}
export interface PreviewRow { row: number; fullName: string; email: string; rollNumber: string; error: string | null }
export interface ImportResult { created: ProvisioningResult[]; failed: PreviewRow[] }

export async function listPeople(params: {
  role?: PersonRole;
  status?: AccountStatus | 'REVIEW_REQUIRED' | 'ALL';
  query?: string;
  departmentId?: number;
  sectionId?: number;
  page?: number;
  size?: number;
  newestFirst?: boolean;
}) {
  return unwrap<PageResponse<Person>>(await api.get('/people', { params }));
}

export function formatStatus(status: string) {
  switch (status) {
    case 'PENDING': return 'Invited';
    case 'TEMPORARY': return 'Password change required';
    default: return status.toLowerCase().replaceAll('_', ' ').replace(/^./, (letter) => letter.toUpperCase());
  }
}
