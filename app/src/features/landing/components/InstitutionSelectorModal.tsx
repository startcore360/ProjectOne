import { type FormEvent, useEffect, useMemo, useState } from "react";
import { Form, Button, Modal, TextField } from "../../../design-system/components";
import { Icon } from "../../../components/ui/Icon";
import {
  buildTargetLoginUrl,
  isValidInstitutionSlug,
  normalizeInstitutionSlug,
} from "../../../lib/tenantHost";
import { landingApi, type PublicInstitutionItem } from "../api/landingApi";

export interface InstitutionSelectorModalProps {
  isOpen: boolean;
  onClose: () => void;
  onNavigate?: (url: string) => void;
}

const MAX_SUGGESTIONS = 5;

const defaultNavigate =(url: string) => {
  window.location.assign(url);
};

export function InstitutionSelectorModal({
  isOpen,
  onClose,
  onNavigate = defaultNavigate,
}: InstitutionSelectorModalProps) {
  const [institutions, setInstitutions] = useState<PublicInstitutionItem[]>([]);
  const [loadingDirectory, setLoadingDirectory] = useState(false);
  const [search, setSearch] = useState("");
  const [showManual, setShowManual] = useState(false);
  const [manualCode, setManualCode] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    if (!isOpen) return;
    let active = true;
    const load = async () => {
      setLoadingDirectory(true);
      try {
        const items = await landingApi.listPublicInstitutions();
        if (!active) return;
        setInstitutions(items);
      } catch {
        if (!active) return;
        setInstitutions([]);
      } finally {
        if (active) setLoadingDirectory(false);
      }
    };
    void load();
    return () => {
      active = false;
    };
  }, [isOpen]);

  const filteredInstitutions = useMemo(() => {
    // Nothing is listed until the person types; then only the closest few matches are shown
    // (names that start with the text come first), never the whole directory.
    const q = search.trim().toLowerCase();
    if (!q) return [];
    const rank = (inst: PublicInstitutionItem) => {
      const name = inst.name.toLowerCase();
      const slug = inst.slug.toLowerCase();
      if (name.startsWith(q) || slug.startsWith(q)) return 0;
      if (name.split(/\s+/).some((w) => w.startsWith(q))) return 1;
      if (name.includes(q) || slug.includes(q)) return 2;
      return 3;
    };
    return institutions
      .filter((inst) => rank(inst) < 3)
      .sort((a, b) => rank(a) - rank(b) || a.name.localeCompare(b.name))
      .slice(0, MAX_SUGGESTIONS);
  }, [institutions, search]);

  // CI-003: tenants that have not opted into the public directory never appear in the search
  // (privacy by default). Searching for one by name then dead-ended on "no match". When a search
  // returns nothing, open the manual-code entry automatically so there is always a way forward.
  useEffect(() => {
    if (!loadingDirectory && search.trim() && filteredInstitutions.length === 0) {
      setShowManual(true);
    }
  }, [loadingDirectory, search, filteredInstitutions.length]);

  const handleSelectSlug = (slug: string) => {
    // Navigation only — remembered preference is saved ONLY after login succeeds.
    onNavigate(buildTargetLoginUrl(slug, window.location));
  };

  const handleManualSubmit = (e: FormEvent) => {
    e.preventDefault();
    const normalized = normalizeInstitutionSlug(manualCode);
    if (!normalized) {
      setError("Enter your institution code to continue.");
      return;
    }
    if (!isValidInstitutionSlug(normalized)) {
      setError("Use only letters, numbers, and hyphens (e.g. greenwood or apex-college).");
      return;
    }
    setError("");
    handleSelectSlug(normalized);
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      kicker="WORKSPACE DISCOVERY"
      title="Sign in to EDU 360"
      description="Search and select your institution below."
      size="sm"
    >
      <div className="selector-form">
        <TextField
          id="institution-search-input"
          label="Search institution"
          placeholder="Type institution name…"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          autoFocus
        />

        {loadingDirectory ? (
          <div className="selector-empty">Loading institutions…</div>
        ) : filteredInstitutions.length > 0 ? (
          <div className="selector-list" role="listbox" aria-label="Institutions">
            {filteredInstitutions.map((inst) => (
              <button
                key={inst.slug}
                type="button"
                role="option"
                aria-selected={false}
                className="selector-item"
                onClick={() => handleSelectSlug(inst.slug)}
              >
                <div>
                  <span className="selector-item__name">{inst.name}</span>
                  <span className="selector-item__meta">
                    {inst.tenantType.replaceAll("_", " ")} · {inst.slug}
                  </span>
                </div>
                <Icon name="chevron-right" size={18} />
              </button>
            ))}
          </div>
        ) : (
          <div className="selector-empty">
            {search.trim()
              ? `No listed institution matching "${search.trim()}". Try the institution code below.`
              : "Start typing your institution name to see matches, or use your institution code below."}
          </div>
        )}

        <div>
          <button
            type="button"
            className="app-text-link"
            style={{ background: "none", border: 0, cursor: "pointer", padding: 0 }}
            onClick={() => {
              setShowManual((v) => !v);
              setError("");
            }}
          >
            {showManual ? "Hide manual code entry" : "Don't see your institution? Enter code manually"}
          </button>
        </div>

        {showManual && (
          <Form className="selector-form" onSubmit={handleManualSubmit} noValidate>
            <TextField
              id="institution-code-input"
              label="Institution code"
              placeholder="e.g. greenwood"
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              value={manualCode}
              onChange={(e) => {
                setManualCode(e.target.value);
                if (error) setError("");
              }}
              error={error}
            />
            <Button type="submit" block>
              Continue to institution login
            </Button>
          </Form>
        )}

        {/* Only EDU 360's own staff use this, so it sits small in the corner instead of competing
            with the institution search that every school user needs. */}
        <div className="selector-footer">
          <button
            type="button"
            className="selector-platform-link"
            onClick={() => handleSelectSlug("platform")}
            title="For EDU 360 Product Owners, Platform Admins and support teams"
          >
            <Icon name="shield" size={14} />
            Platform console
          </button>
        </div>
      </div>
    </Modal>
  );
}
