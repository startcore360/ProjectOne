import { useAsync } from "../../../hooks";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../services/apiHelper";

/** useAsync with the two error cases every leave page shows: "no access" and a message with a retry. */
export function useLoad<T>(load: () => Promise<T>, enabled = true) {
  const { data, error, loading, run } = useAsync(load, { immediate: enabled });
  const denied = error ? getPermissionDenialDetails(error) : null;
  return { data, loading, denied, error: error && !denied ? getApiErrorMessage(error) : "", reload: () => void run() };
}
