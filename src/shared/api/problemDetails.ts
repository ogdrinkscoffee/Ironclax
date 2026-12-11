export interface ProblemDetails {
  type: string;
  title: string;
  status: number;
  detail: string;
  instance?: string;
  code?: string;
}

const DEFAULT_TITLES: Record<number, string> = {
  400: 'Bad Request',
  401: 'Unauthorized',
  403: 'Forbidden',
  404: 'Not Found',
  413: 'Payload Too Large',
  422: 'Unprocessable Content',
  429: 'Too Many Requests',
  500: 'Internal Server Error',
  502: 'Bad Gateway',
  503: 'Service Unavailable',
  504: 'Gateway Timeout',
};

const DEFAULT_TYPE_SLUGS: Record<number, string> = {
  400: 'bad-request',
  401: 'unauthorized',
  403: 'forbidden',
  404: 'not-found',
  413: 'payload-too-large',
  422: 'validation-failed',
  429: 'rate-limit-exceeded',
  500: 'internal-error',
  502: 'upstream-error',
  503: 'service-unavailable',
  504: 'upstream-timeout',
};

export interface BuildProblemDetailsInput {
  status: number;
  detail: string;
  title?: string;
  type?: string;
  instance?: string;
  code?: string;
}

export function buildProblemDetails({
  status,
  detail,
  title,
  type,
  instance,
  code,
}: BuildProblemDetailsInput): ProblemDetails {
  const safeStatus = Number.isInteger(status) && status >= 400 && status <= 599 ? status : 500;
  const slug = DEFAULT_TYPE_SLUGS[safeStatus] ?? 'error';
  const problem: ProblemDetails = {
    type: type ?? `https://ironclax-os.freecode.page/problems/${slug}`,
    title: title ?? DEFAULT_TITLES[safeStatus] ?? 'Request Error',
    status: safeStatus,
    detail: detail.trim() || DEFAULT_TITLES[safeStatus] || 'Request failed.',
  };
  if (instance) {
    problem.instance = instance;
  }
  if (code) {
    problem.code = code;
  }
  return problem;
}

export function isProblemDetails(value: unknown): value is ProblemDetails {
  if (!value || typeof value !== 'object' || Array.isArray(value)) return false;
  const obj = value as Record<string, unknown>;
  return (
    typeof obj.type === 'string' &&
    typeof obj.title === 'string' &&
    typeof obj.status === 'number' &&
    typeof obj.detail === 'string'
  );
}

export function extractApiErrorMessage(payload: unknown, fallback: string): string {
  if (isProblemDetails(payload) && payload.detail.trim()) {
    return payload.detail.trim();
  }
  if (payload && typeof payload === 'object' && !Array.isArray(payload)) {
    const record = payload as Record<string, unknown>;
    if (typeof record.detail === 'string' && record.detail.trim()) {
      return record.detail.trim();
    }
    if (typeof record.error === 'string' && record.error.trim()) {
      return record.error.trim();
    }
    if (typeof record.title === 'string' && record.title.trim()) {
      return record.title.trim();
    }
  }
  return fallback;
}
