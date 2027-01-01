import { useEffect, useState } from "react";
import api from "../../services/axios";

type Branding = {
  hasLogo: boolean;
  logoVersion: string | null;
  primary: string | null;
  accent: string | null;
  // platform.tenant.tenant_name - the school/institution name shown in the app shell.
  tenantName?: string | null;
  // platform.tenant.tenant_type (STANDALONE_SCHOOL / STANDALONE_COLLEGE / UNIVERSITY_GROUP) - lets
  // the shell label the scope "School"/"College"/"University" instead of defaulting to "University".
  tenantType?: string | null;
};

const HEX = /^#[0-9A-Fa-f]{6}$/;

/** "white" or "black", whichever reads better on the tenant's colour (WCAG relative luminance). */
export function textColorOn(hex: string): "white" | "black" {
  const [r, g, b] = [1, 3, 5].map((start) => {
    const channel = parseInt(hex.slice(start, start + 2), 16) / 255;
    return channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
  });
  const luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  return 1.05 / (luminance + 0.05) >= (luminance + 0.05) / 0.05 ? "white" : "black";
}

interface CachedBranding {
  data: Branding;
  objectUrl: string | null;
}

const brandingCache = new Map<string, CachedBranding>();
const pendingFetches = new Map<string, Promise<CachedBranding | null>>();

export function clearBrandingCache(tenantId?: string) {
  if (tenantId) {
    const cached = brandingCache.get(tenantId);
    if (cached?.objectUrl) {
      try { URL.revokeObjectURL(cached.objectUrl); } catch { /* ignore */ }
    }
    brandingCache.delete(tenantId);
    pendingFetches.delete(tenantId);
  } else {
    for (const cached of brandingCache.values()) {
      if (cached.objectUrl) {
        try { URL.revokeObjectURL(cached.objectUrl); } catch { /* ignore */ }
      }
    }
    brandingCache.clear();
    pendingFetches.clear();
  }
}

const reloadListeners = new Set<() => void>();

/** After the logo changed: every place that shows it reads it again, without a page refresh. */
export function reloadBranding(tenantId: string) {
  clearBrandingCache(tenantId);
  reloadListeners.forEach((listener) => listener());
}

async function fetchBranding(tenantId: string): Promise<CachedBranding | null> {
  try {
    const { data } = await api.get<Branding>(`/tenants/${tenantId}/branding`);
    let objectUrl: string | null = null;
    if (data.hasLogo) {
      try {
        const res = await api.get<Blob>(`/tenants/${tenantId}/branding/logo`, { responseType: "blob" });
        objectUrl = URL.createObjectURL(res.data);
      } catch {
        /* Logo fetch failure - keep objectUrl null */
      }
    }
    const cached: CachedBranding = { data, objectUrl };
    brandingCache.set(tenantId, cached);
    return cached;
  } catch {
    /* No branding or not reachable */
    return null;
  } finally {
    pendingFetches.delete(tenantId);
  }
}

// E1-S4: a signed-in tenant user's app shell shows the tenant logo and brand colours. Colours are
// applied by overriding the existing design-system tokens (never new ones), and removed again when
// the user leaves the tenant (sign-out, platform console). Any failure just keeps EDU 360's look.
// Branding is cached per session keyed by tenantId so remounting does not refetch.
export interface TenantBrandingState {
  logoUrl: string | null;
  /** The tenant's display name; null when unknown (failed fetch, platform user, blank name). */
  tenantName: string | null;
  /** The tenant kind (STANDALONE_SCHOOL / STANDALONE_COLLEGE / UNIVERSITY_GROUP); null when unknown. */
  tenantType: string | null;
  /** True until the first branding response (or failure) for this tenant has arrived. */
  loading: boolean;
}

function nameOf(cached: CachedBranding | undefined): string | null {
  return cached?.data.tenantName?.trim() || null;
}

function typeOf(cached: CachedBranding | undefined): string | null {
  return cached?.data.tenantType?.trim() || null;
}

export function useTenantBranding(tenantId: string | null | undefined): TenantBrandingState {
  const [logoUrl, setLogoUrl] = useState<string | null>(() => {
    if (!tenantId) return null;
    return brandingCache.get(tenantId)?.objectUrl ?? null;
  });
  const [tenantName, setTenantName] = useState<string | null>(() => (tenantId ? nameOf(brandingCache.get(tenantId)) : null));
  const [tenantType, setTenantType] = useState<string | null>(() => (tenantId ? typeOf(brandingCache.get(tenantId)) : null));
  const [loading, setLoading] = useState<boolean>(() => !!tenantId && !brandingCache.has(tenantId));

  const [turn, setTurn] = useState(0);
  useEffect(() => {
    const again = () => setTurn((old) => old + 1);
    reloadListeners.add(again);
    return () => {
      reloadListeners.delete(again);
    };
  }, []);

  useEffect(() => {
    if (!tenantId) {
      void Promise.resolve().then(() => {
        setLogoUrl(null);
        setTenantName(null);
        setTenantType(null);
        setLoading(false);
      });
      return undefined;
    }

    let active = true;
    const root = document.documentElement;
    const applied: string[] = [];

    const applyBranding = (cached: CachedBranding) => {
      const { data, objectUrl } = cached;
      if (data.primary && HEX.test(data.primary)) {
        root.style.setProperty("--color-action-primary", data.primary);
        applied.push("--color-action-primary");
        const hover = `color-mix(in srgb, ${data.primary} 85%, black)`;
        root.style.setProperty("--color-action-primary-hover", hover);
        applied.push("--color-action-primary-hover");
        // The text on that colour must stay readable, in the light and the dark theme.
        root.style.setProperty("--color-text-on-brand", textColorOn(data.primary));
        applied.push("--color-text-on-brand");
      }
      if (data.accent && HEX.test(data.accent)) {
        root.style.setProperty("--color-accent", data.accent);
        applied.push("--color-accent");
      }
      if (active) {
        setLogoUrl(objectUrl);
        setTenantName(nameOf(cached));
        setTenantType(typeOf(cached));
        setLoading(false);
      }
    };

    const cached = brandingCache.get(tenantId);
    if (cached) {
      applyBranding(cached);
    } else {
      let fetchPromise = pendingFetches.get(tenantId);
      if (!fetchPromise) {
        fetchPromise = fetchBranding(tenantId);
        pendingFetches.set(tenantId, fetchPromise);
      }
      fetchPromise.then((result) => {
        if (!active) return;
        if (!result) {
          setLoading(false);
          return;
        }
        applyBranding(result);
      });
    }

    return () => {
      active = false;
      applied.forEach((name) => root.style.removeProperty(name));
      setLogoUrl(null);
    };
  }, [tenantId, turn]);

  return { logoUrl, tenantName, tenantType, loading };
}

