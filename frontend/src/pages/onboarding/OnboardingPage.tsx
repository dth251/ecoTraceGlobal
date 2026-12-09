import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router-dom";
import { Card } from "@/components/ui/Card";
import { FacilityStep } from "@/pages/onboarding/steps/FacilityStep";
import { IndustryStep } from "@/pages/onboarding/steps/IndustryStep";
import { Button } from "@/components/ui/Button";
import { PeriodStep } from "@/pages/onboarding/steps/PeriodStep";
import { ProductStep } from "@/pages/onboarding/steps/ProductStep";
import { useContextStore } from "@/stores/contextStore";

export function OnboardingPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { setFacility, setPeriod } = useContextStore();
  const [step, setStep] = useState<1 | 2 | 3 | 4>(1);
  const [createdFacilityId, setCreatedFacilityId] = useState<string>("");

  return (
    <div className="mx-auto max-w-2xl py-6">
      <Card
        title={t("onboarding.title")}
        description={step === 1 ? t("industryProfile.description") : t(`onboarding.step${step - 1}Title`)}
      >
        <div className="mb-4 flex gap-2">
          {[1, 2, 3, 4].map((s) => (
            <div
              key={s}
              className="min-w-0 flex-1"
            ><div className={`mb-2 h-1.5 rounded-full ${s <= step ? "bg-brand" : "bg-slate-200"}`} />
              <span className={`text-[10px] sm:text-xs ${s === step ? "font-semibold text-brand" : "text-slate-500"}`} aria-current={s === step ? "step" : undefined}>{s}. {t(`industryProfile.steps.${s}`)}</span>
            </div>
          ))}
        </div>

        {step === 1 && <IndustryStep onCompleted={() => setStep(2)} />}
        {step === 2 && (
          <div className="space-y-4">
          <FacilityStep
            onCompleted={(facility) => {
              setCreatedFacilityId(facility.id);
              setFacility(facility.id);
              setStep(3);
            }}
          />
          <Button variant="ghost" onClick={() => setStep(1)}>{t("common.back")}</Button>
          </div>
        )}

        {step === 3 && (
          <ProductStep onBack={() => setStep(2)} onCompleted={() => setStep(4)} />
        )}

        {step === 4 && (
          <PeriodStep
            facilityId={createdFacilityId}
            onBack={() => setStep(3)}
            onCompleted={(period) => {
              setPeriod(period.id);
              navigate("/documents", { replace: true });
            }}
          />
        )}
      </Card>
    </div>
  );
}

export default OnboardingPage;
