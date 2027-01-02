import { describe, expect, it } from "vitest";
import { API_ERROR_TEXT, getApiErrorMessage, getApiFieldErrors, isSessionExpiredError } from "./apiErrors";
import { getApiErrorMessage as viaApiHelper, ApiHelper } from "../services/apiHelper";
import { getApiErrorMessage as viaServices } from "../services";

function http(status: number, data: Record<string, unknown> = {}) {
  return { isAxiosError: true, response: { status, data } };
}
function transport(code: string) {
  return { isAxiosError: true, code, message: `${code} raw text` };
}

describe("getApiErrorMessage: one plain-language source", () => {
  it("keeps the old import paths pointing at the same function", () => {
    expect(viaApiHelper).toBe(getApiErrorMessage);
    expect(viaServices).toBe(getApiErrorMessage);
    expect(ApiHelper.normalizeError(http(404))).toBe(getApiErrorMessage(http(404)));
  });

  it("explains network failure and timeouts with a next step, never the axios text", () => {
    expect(getApiErrorMessage(transport("ERR_NETWORK"))).toBe(API_ERROR_TEXT.network);
    expect(getApiErrorMessage(transport("ECONNABORTED"))).toBe(API_ERROR_TEXT.timeout);
    expect(getApiErrorMessage({ isAxiosError: true, message: "Network Error" })).toBe(API_ERROR_TEXT.network);
  });

  it("maps 401, 404, 413, 429 and 5xx to fixed sentences", () => {
    expect(getApiErrorMessage(http(401))).toBe(API_ERROR_TEXT.session);
    expect(getApiErrorMessage(http(404, { error: "Student 7 not found" }))).toBe(API_ERROR_TEXT.notFound);
    expect(getApiErrorMessage(http(404, { code: "REFERENCE_NOT_FOUND", message: "Choose another academic year." }))).toBe("Choose another academic year.");
    expect(getApiErrorMessage(http(404, { code: "REFERENCE_NOT_FOUND", message: "Referenced entity was not found in the current scope." }))).toBe(API_ERROR_TEXT.notFound);
    expect(getApiErrorMessage(http(413))).toBe(API_ERROR_TEXT.tooLarge);
    expect(getApiErrorMessage(http(429))).toBe(API_ERROR_TEXT.tooMany);
    const internal = http(500, {
      code: "INTERNAL_ERROR",
      error: "An unexpected error occurred. Please contact support quoting correlation ID: 3f2a9c1e-1111-2222-3333-444455556666",
    });
    expect(getApiErrorMessage(internal)).toBe(API_ERROR_TEXT.server);
    expect(getApiErrorMessage(internal)).not.toMatch(/correlation|INTERNAL_ERROR/i);
  });

  it("names the action and roles on a 403 when the server sent them", () => {
    expect(getApiErrorMessage(http(403, { actionDescription: "publish results", heldBy: ["Principal"] }))).toBe(
      "You don't have permission to publish results. Ask a Principal to do this, or switch to a role that can.",
    );
    expect(getApiErrorMessage(http(403, { code: "ACTION_NOT_GRANTED" }))).toBe(API_ERROR_TEXT.forbidden);
  });

  it("separates 409 kinds: version conflict, duplicate and business conflict", () => {
    expect(getApiErrorMessage(http(412))).toBe(API_ERROR_TEXT.changed);
    expect(getApiErrorMessage(http(409, { code: "VERSION_CONFLICT", error: "VERSION_CONFLICT" }))).toBe(API_ERROR_TEXT.changed);
    expect(getApiErrorMessage(http(409, { code: "DUPLICATE_RESOURCE" }))).toBe(API_ERROR_TEXT.duplicate);
    expect(getApiErrorMessage(http(409, { code: "DUPLICATE_RESOURCE", error: "A user with this email already exists." }))).toBe(
      "A user with this email already exists.",
    );
    expect(getApiErrorMessage(http(409, { code: "TERM_LOCKED", error: "The term is locked for this date." }))).toBe(
      "The term is locked for this date.",
    );
  });

  it("turns validation failures into field-friendly text", () => {
    const err = http(400, { code: "VALIDATION_FAILED", fieldErrors: { email: "must be a well-formed email address", name: "must not be blank" } });
    expect(getApiErrorMessage(err)).toBe("Enter a valid email address. This field is required.");
    expect(getApiFieldErrors(err)).toEqual({ email: "Enter a valid email address.", name: "This field is required." });
    expect(getApiErrorMessage(http(400, { code: "VALIDATION_FAILED", error: "Required parameter 'x' is missing." }))).toBe(
      API_ERROR_TEXT.validation,
    );
  });

  it("never shows internal codes, class names or generic rule text", () => {
    expect(getApiErrorMessage(http(422, { code: "BUSINESS_RULE_VIOLATION", error: "The requested operation violates a business rule constraint." }))).toBe(
      API_ERROR_TEXT.rule,
    );
    expect(getApiErrorMessage(http(400, { error: "Malformed JSON request body" }))).toBe(API_ERROR_TEXT.badRequest);
    expect(getApiErrorMessage(http(422, { error: "FEE_STRUCTURE_LOCKED" }))).toBe(API_ERROR_TEXT.generic);
    expect(getApiErrorMessage(http(422, { error: "java.lang.IllegalStateException: boom" }))).toBe(API_ERROR_TEXT.generic);
    expect(getApiErrorMessage(http(422, { error: "Fees are already published. (code: FEE_PUBLISHED)" }))).toBe("Fees are already published.");
  });

  it("never shows raw JS error text, but keeps sentences our own code throws for people", () => {
    expect(getApiErrorMessage(new TypeError("Cannot read properties of undefined (reading 'id')"))).toBe(API_ERROR_TEXT.generic);
    expect(getApiErrorMessage(new Error("No refresh token"))).toBe(API_ERROR_TEXT.generic);
    expect(getApiErrorMessage(new Error("Map service answered 503"))).toBe(API_ERROR_TEXT.generic);
    expect(getApiErrorMessage(new Error("Choose the academic year before accepting a template."))).toBe(
      "Choose the academic year before accepting a template.",
    );
    expect(getApiErrorMessage(undefined)).toBe(API_ERROR_TEXT.generic);
    expect(getApiErrorMessage({ weird: true })).toBe(API_ERROR_TEXT.generic);
  });

  it("isSessionExpiredError is true only for 401", () => {
    expect(isSessionExpiredError(http(401))).toBe(true);
    expect(isSessionExpiredError(http(403))).toBe(false);
    expect(isSessionExpiredError(new Error("x"))).toBe(false);
  });
});
