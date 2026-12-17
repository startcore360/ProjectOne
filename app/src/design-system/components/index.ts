export { AppLoader } from "./AppLoader";
export type { AppLoaderProps } from "./AppLoader";
export { default as Button } from "./Button";
export type { ButtonProps, ButtonVariant, ButtonSize } from "./Button";
export { default as TextField } from "./TextField";
export type { TextFieldProps } from "./TextField";
export {
  validateRequired,
  validateEmail,
  validateNationalIdLast4,
  validatePersonName,
  validateFormat,
  validateField,
  cleanFieldLabel,
  PERSON_NAME,
} from "./formValidation";
export type { FieldConstraints, FieldRule } from "./formValidation";
export { useFieldValidation, LIVE_VALIDATION_DELAY_MS } from "./useFieldValidation";
export { validateFormElement } from "./formSubmitGuard";
export { Form } from "./Form";
export { useFormSubmitGuard } from "./useFormSubmitGuard";
export type { FormProps } from "./Form";
export { default as PhoneField } from "./PhoneField";
export { isPhoneBlank, validatePhoneNumber } from "./phoneUtils";
export type { PhoneFieldProps } from "./PhoneField";
export { default as PasswordField } from "./PasswordField";
export type { PasswordFieldProps } from "./PasswordField";
export { default as SelectField } from "./SelectField";
export type { SelectFieldProps, SelectOption } from "./SelectField";
export { default as TextAreaField } from "./TextAreaField";
export type { TextAreaFieldProps } from "./TextAreaField";
export { default as DateField } from "./DateField";
export type { DateFieldProps } from "./DateField";
export { default as DateTimeField } from "./DateTimeField";
export type { DateTimeFieldProps } from "./DateTimeField";
export { default as CheckboxField } from "./CheckboxField";
export { default as MultiSelectField } from "./MultiSelectField";
export type { MultiSelectOption } from "./MultiSelectField";
export type { CheckboxFieldProps } from "./CheckboxField";
export { default as LinkButton } from "./LinkButton";
export { default as Kicker } from "./Kicker";

// Design System Core UI Primitives
export { DataTable } from "./DataTable";
export type { DataTableProps } from "./DataTable";
export { SearchBox } from "./SearchBox";
export type { SearchBoxProps } from "./SearchBox";
export { Panel } from "./Panel";
export type { PanelProps } from "./Panel";
// Metric and Kpi are deprecated aliases of MetricCard; Status is a deprecated alias of StatusBadge.
export { MetricCard, Metric, Kpi } from "./MetricCard";
export type { MetricCardProps } from "./MetricCard";
export { StatusBadge, Status, humanizeStatus, getStatusTone } from "./StatusBadge";
export type { StatusBadgeProps } from "./StatusBadge";
export { Notice } from "./Notice";
export type { NoticeProps } from "./Notice";
export { ErrorSummary } from "./ErrorSummary";
export type { ErrorSummaryItem, ErrorSummaryProps } from "./ErrorSummary";
export { SampleNote } from "./SampleNote";
export type { SampleNoteProps } from "./SampleNote";
export { Modal } from "./Modal";
export type { ModalProps, ModalSize } from "./Modal";
export { ConfirmDialog } from "./ConfirmDialog";
export type { ConfirmDialogProps } from "./ConfirmDialog";
export { useReasonDialog } from "./ReasonDialog";
export type { ReasonRequest } from "./ReasonDialog";
export { Tabs } from "./Tabs";
export { ActionMenu } from "./ActionMenu";
export type { ActionMenuItem } from "./ActionMenu";
export type { TabsProps, TabItem } from "./Tabs";
export { EmptyState } from "./EmptyState";
export type { EmptyStateProps } from "./EmptyState";
export { Badge } from "./Badge";
export type { BadgeProps, BadgeTone } from "./Badge";
export { Spinner } from "./Spinner";
export type { SpinnerProps } from "./Spinner";
export { ErrorState } from "./ErrorState";
export type { ErrorStateProps } from "./ErrorState";
export { PermissionDeniedState } from "./PermissionDeniedState";
export type { PermissionDeniedStateProps } from "./PermissionDeniedState";
export { PageHeader } from "./PageHeader";
export { SetupChecklist } from "./SetupChecklist";
export type { SetupChecklistProps, SetupChecklistStep, SetupStepStatus } from "./SetupChecklist";
export type { PageHeaderProps } from "./PageHeader";
export { Pagination } from "./Pagination";
export type { PaginationProps } from "./Pagination";
export { ShareMenu } from "./ShareMenu";
export type { ShareMenuProps } from "./ShareMenu";
export { default as Toast } from "./Toast";
export type { ToastProps } from "./Toast";
export { default as ToastHost } from "./ToastHost";
export type { ToastHostProps } from "./ToastHost";
export { toastRegistry, toast } from "./toastRegistry";
export type { ToastItem, ToastVariant, ToastAction, ToastListener, ToastPosition } from "./toastRegistry";

// Skeleton Loading System
export {
  SkeletonText,
  SkeletonAvatar,
  SkeletonCard,
  SkeletonMetricCard,
  SkeletonTable,
  SkeletonPage,
} from "./Skeleton";
export type { SkeletonProps } from "./Skeleton";

// Wave 0 shared parts (one source of truth; old components/ui|feedback|layout paths re-export these)
export { Drawer } from "./Drawer";
export type { DrawerProps, DrawerSide, DrawerSize } from "./Drawer";
export { Breadcrumb } from "./Breadcrumb";
export type { BreadcrumbProps, BreadcrumbItem } from "./Breadcrumb";
export { Tooltip } from "./Tooltip";
export type { TooltipProps, TooltipPlacement } from "./Tooltip";
export { Radio, RadioGroup } from "./RadioGroup";
export type { RadioProps, RadioGroupProps, RadioOption } from "./RadioGroup";
export { Switch } from "./Switch";
export type { SwitchProps } from "./Switch";
export { FormField } from "./FormField";
export type { FormFieldProps, FormFieldControlProps } from "./FormField";
export { FileInput } from "./FileInput";
export type { FileInputProps } from "./FileInput";
export { FormModal } from "./FormModal";
export type { FormModalProps } from "./FormModal";
export { useDialogFocus } from "./useDialogFocus";

// Shared hooks and breakpoints, re-exported so screens can take everything from one path.
export { useMediaQuery } from "../../hooks/useMediaQuery";
export { useAsync } from "../../hooks/useAsync";
export type { AsyncState, UseAsyncOptions, UseAsyncResult } from "../../hooks/useAsync";
export { useConfirm } from "../../hooks/useConfirm";
export type { ConfirmRequest } from "../../hooks/useConfirm";
export { BREAKPOINTS, maxWidthQuery, minWidthQuery } from "../breakpoints";
export type { Breakpoint } from "../breakpoints";
