import { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { documentsApi } from "@/api/documents";
import { authHeaders, BASE } from "@/api/client";
import { DocumentViewer } from "@/pages/documents/entry/DocumentViewer";
import { useIndustrySession } from "@/queries/useIndustryProfile";
import type { DocumentItem } from "@/types/domain";

export function DocumentInspection({ document }: { document: DocumentItem }) {
  const session = useIndustrySession();
  return <Inspection key={`${session}:${document.id}`} document={document} />;
}
function Inspection({ document }: { document: DocumentItem }) {
  const { t } = useTranslation();
  const [file, setFile] = useState<{ url: string; type: string } | null>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let cancelled = false;
    let objectUrl: string | null = null;
    void (async () => {
      try {
        const info = await documentsApi.fileUrl(document.id);
        let url = info.url;
        if (!url) {
          const res = await fetch(BASE + info.contentPath, { headers: authHeaders() });
          if (!res.ok) throw new Error("file");
          objectUrl = URL.createObjectURL(await res.blob());
          url = objectUrl;
        }
        if (!cancelled) setFile({ url, type: info.contentType });
      } catch {
        if (!cancelled) setFailed(true);
      }
    })();
    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [document.id]);
  if (failed) return <p role="alert">{t("reconciliation.error")}</p>;
  return (
    <section aria-label={t("reconciliation.view")} className="h-[32rem]">
      <DocumentViewer fileUrl={file?.url} contentType={file?.type} fileName={document.fileName} />
    </section>
  );
}
