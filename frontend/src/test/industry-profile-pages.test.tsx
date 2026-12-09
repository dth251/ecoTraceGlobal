import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { SettingsPage } from "@/pages/settings/SettingsPage";
import { OnboardingPage } from "@/pages/onboarding/OnboardingPage";
import { RequireRole } from "@/components/auth/RequireRole";
import { organizationApi } from "@/api/organization";
import { facilitiesApi } from "@/api/facilities";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, Role } from "@/types/domain";
import i18n from "@/i18n";
let client:QueryClient;
function mount(page:React.ReactNode,role:Role="OWNER") {
  useAuthStore.getState().setSession({accessToken:"local",refreshToken:"local",user:{id:"one",organizationId:"org",role}} as AuthResponse);
  client=new QueryClient({defaultOptions:{queries:{retry:false}}});
  return render(<MemoryRouter future={{v7_startTransition:true,v7_relativeSplatPath:true}}><QueryClientProvider client={client}>{page}</QueryClientProvider></MemoryRouter>);
}
beforeEach(async()=>{
  await i18n.changeLanguage("en");
  vi.spyOn(organizationApi,"industryProfile").mockResolvedValue({industry:null,norms:[]});
  vi.spyOn(organizationApi,"effectiveNorms").mockRejectedValue(new Error("offline"));
  vi.spyOn(organizationApi,"updateIndustryProfile").mockResolvedValue({industry:"TEXTILE",norms:[]});
  vi.spyOn(facilitiesApi,"create");
});
afterEach(()=>{cleanup();client?.clear();vi.restoreAllMocks();useAuthStore.getState().logout();});
it("saves B1 before entering the factory step even when norms are unavailable",async()=>{
  mount(<OnboardingPage/>);await screen.findByLabelText("Industry");
  expect(screen.queryByLabelText("Facility name")).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button",{name:"Save & continue"}));
  await screen.findByLabelText("Facility name");expect(facilitiesApi.create).not.toHaveBeenCalled();
});
it("blocks returning to B1 while a facility is being created",async()=>{
  let finish!:(value:Awaited<ReturnType<typeof facilitiesApi.create>>)=>void;
  vi.mocked(facilitiesApi.create).mockImplementation(()=>new Promise(resolve=>{finish=resolve;}));
  mount(<OnboardingPage/>);await screen.findByLabelText("Industry");
  fireEvent.click(screen.getByRole("button",{name:"Save & continue"}));await screen.findByLabelText("Facility name");
  fireEvent.change(screen.getByLabelText("Facility name"),{target:{value:"B1 factory"}});
  fireEvent.click(screen.getByRole("button",{name:"Next"}));
  await waitFor(()=>expect(finish).toBeTypeOf("function"));
  expect(screen.getByRole("button",{name:"Back"})).toBeDisabled();
  await act(async()=>finish({id:"one",name:"B1 factory"} as Awaited<ReturnType<typeof facilitiesApi.create>>));
});
it("offers the shared form to EDITOR without OWNER tabs",async()=>{
  mount(<SettingsPage/>,"EDITOR");
  expect(screen.queryByRole("tab",{name:"Organization"})).not.toBeInTheDocument();
  await userEvent.click(screen.getByRole("tab",{name:"Industry & norms"}));
  await screen.findByLabelText("Industry");expect(screen.getByRole("button",{name:"Save changes"})).toBeVisible();
});
it.each(["VIEWER","SYSTEM_ADMIN"] as const)("has a read-only settings form for %s",async role=>{
  mount(<SettingsPage/>,role);await userEvent.click(screen.getByRole("tab",{name:"Industry & norms"}));
  await screen.findByLabelText("Industry");expect(screen.getByLabelText("Industry")).toBeDisabled();
  expect(screen.queryByRole("button",{name:"Save changes"})).not.toBeInTheDocument();
});
it("does not allow EDITOR through the existing onboarding guard",()=>{
  mount(<RequireRole min="OWNER"><OnboardingPage/></RequireRole>,"EDITOR");
  expect(screen.queryByText("Save & continue")).not.toBeInTheDocument();
});
it("provides a dashboard exit instead of progressing for SYSTEM_ADMIN",async()=>{
  mount(<OnboardingPage/>,"SYSTEM_ADMIN");await screen.findByLabelText("Industry");
  expect(screen.getByRole("link",{name:"Back to Dashboard"})).toHaveAttribute("href","/dashboard");
  expect(screen.queryByRole("button",{name:"Save & continue"})).not.toBeInTheDocument();
});
