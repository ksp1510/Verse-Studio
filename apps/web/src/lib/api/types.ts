/** Mirrors com.versestudio.common.api.ApiResponse on the server. */
export interface ApiEnvelope<T> {
  success: boolean;
  data: T | null;
  error: ApiErrorBody | null;
  timestamp: string;
}

/** Mirrors com.versestudio.common.api.ApiError on the server. */
export interface ApiErrorBody {
  code: string;
  message: string;
  details?: FieldViolation[];
  requestId?: string;
}

export interface FieldViolation {
  field: string;
  message: string;
}

/** Mirrors com.versestudio.common.api.PageResponse on the server. */
export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}
