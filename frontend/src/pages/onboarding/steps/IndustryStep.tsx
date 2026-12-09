import { IndustryProfileForm } from "@/components/organization/IndustryProfileForm";

export function IndustryStep({onCompleted}: {onCompleted: () => void}) {
  return <IndustryProfileForm mode="onboarding" onSaved={onCompleted}/>;
}
