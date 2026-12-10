import { useTranslation } from "react-i18next";
import { Card } from "@/components/ui/Card";
import { IndustryProfileForm } from "@/components/organization/IndustryProfileForm";

export function IndustryProfileTab() {
  const {t} = useTranslation();
  return <Card title={t("industryProfile.title")} description={t("industryProfile.description")}><IndustryProfileForm mode="settings"/></Card>;
}
