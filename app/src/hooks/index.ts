// Lets other files import these shared hooks from one short path.
export { useClickOutside } from "./useClickOutside";
export { useDebounce } from "./useDebounce";
export { useUrlFilters } from "./useUrlFilters";
export { useFormErrors } from "./useFormErrors";
export { useFeedback, feedback, FIELD_ERRORS_SUMMARY } from "./useFeedback";
export type { Feedback, FeedbackErrorOptions, FeedbackToastOptions } from "./useFeedback";
export { useMediaQuery } from "./useMediaQuery";
export { useAsync } from "./useAsync";
export type { AsyncState, UseAsyncOptions, UseAsyncResult } from "./useAsync";
export { useConfirm } from "./useConfirm";
export type { ConfirmRequest } from "./useConfirm";
export { useInstitutions, invalidateInstitutions, clearInstitutionsCache } from "./useInstitutions";
export type { UseInstitutionsResult } from "./useInstitutions";
