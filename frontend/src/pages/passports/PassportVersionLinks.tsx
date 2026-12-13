import { useTranslation } from "react-i18next";

export interface VersionLinks {
  issuedAt?: string;
  revokedAt?: string | null;
  versionNumber?: number;
  previousPublicCode?: string | null;
  replacementPublicCode?: string | null;
  latestPublicCode?: string | null;
}
export function PassportVersionLinks({ publicCode, ...version }: { publicCode: string } & VersionLinks) {
  const { t, i18n } = useTranslation();
  return (
    <div className="space-y-1 text-sm">
      {version.issuedAt && (
        <p>
          {t("passportVersions.issuedAt")}:{" "}
          <time dateTime={version.issuedAt}>{new Date(version.issuedAt).toLocaleString(i18n.language)}</time>
        </p>
      )}
      {version.revokedAt && (
        <p>
          {t("passportVersions.revokedAt")}:{" "}
          <time dateTime={version.revokedAt}>
            {new Date(version.revokedAt).toLocaleString(i18n.language)}
          </time>
        </p>
      )}
      <p>{t("passportVersions.version", { number: version.versionNumber ?? 1 })}</p>
      {version.previousPublicCode && (
        <a className="block underline" href={`/verify/${encodeURIComponent(version.previousPublicCode)}`}>
          {t("passportVersions.previous")}
        </a>
      )}
      {version.latestPublicCode && version.latestPublicCode !== publicCode && (
        <a className="block underline" href={`/verify/${encodeURIComponent(version.latestPublicCode)}`}>
          {t("passportVersions.latest")}
        </a>
      )}
    </div>
  );
}
