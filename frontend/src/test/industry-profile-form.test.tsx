import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { IndustryProfileForm } from "@/components/organization/IndustryProfileForm";
import { organizationApi } from "@/api/organization";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, EffectiveNorms, IndustryProfile, Role } from "@/types/domain";
import i18n from "@/i18n";

const profile: IndustryProfile={industry:"STEEL",norms:[{metric:"ELECTRICITY_KWH_PER_T",value:0,unit:"kWh/t",note:"meter"},{metric:"MATERIAL_LOSS_PCT",value:12,unit:"%",note:"factory"}]};
const norms: EffectiveNorms={industry:"STEEL",norms:{ELECTRICITY_KWH_PER_T:{min:1,typical:2,max:3,unit:"kWh/t",origin:"INDUSTRY_DEFAULT",source:"Test source",assumption:true}},thresholds:{}};
function login(role:Role="OWNER",org="org") {useAuthStore.getState().setSession({accessToken:"local",refreshToken:"local",user:{id:"one",organizationId:org,role}} as AuthResponse);}
let client: QueryClient;
function mount(mode:"settings"|"onboarding"="settings",onSaved=vi.fn()) {
  client=new QueryClient({defaultOptions:{queries:{retry:false},mutations:{retry:false}}});
  return render(<QueryClientProvider client={client}><IndustryProfileForm mode={mode} onSaved={onSaved}/></QueryClientProvider>);
}
const change=(label:string,value:string)=>fireEvent.change(screen.getByLabelText(label),{target:{value}});
const save=()=>fireEvent.click(screen.getByRole("button",{name:"Save changes"}));
beforeEach(async()=>{
  login();await i18n.changeLanguage("en");
  vi.spyOn(organizationApi,"industryProfile").mockResolvedValue(profile);
  vi.spyOn(organizationApi,"effectiveNorms").mockResolvedValue(norms);
  vi.spyOn(organizationApi,"updateIndustryProfile").mockImplementation(async body=>({...body,norms:body.norms.map(n=>({...n,unit:n.metric==="MATERIAL_LOSS_PCT"?"%":"kWh/t"}))}));
});
afterEach(()=>{cleanup();client?.clear();vi.restoreAllMocks();useAuthStore.getState().logout();});
it("loads existing zero, preserves notes and removes only a blank override",async()=>{
  mount();await screen.findByLabelText("Industry");
  expect(screen.getByLabelText("Electricity (kWh/tonne of product)")).toHaveValue("0");
  change("Electricity (kWh/tonne of product)","");save();
  await screen.findByText("Changes saved.");
  expect(organizationApi.updateIndustryProfile).toHaveBeenCalledWith({industry:"STEEL",norms:[{metric:"MATERIAL_LOSS_PCT",value:12,note:"factory"}]});
});
it("defaults a new profile to textile without autosave or inserting default values",async()=>{
  vi.mocked(organizationApi.industryProfile).mockResolvedValue({industry:null,norms:[]});
  mount();await screen.findByLabelText("Industry");
  expect(screen.getByLabelText("Industry")).toHaveValue("TEXTILE");
  expect(screen.getByLabelText("Electricity (kWh/tonne of product)")).toHaveValue("");
  expect(organizationApi.updateIndustryProfile).not.toHaveBeenCalled();
});
it("hides mismatched hints and retains draft through background refetch",async()=>{
  mount();await screen.findByText("Test source");
  change("Industry","OTHER");change("Electricity (kWh/tonne of product)","3500");
  expect(screen.queryByText("Test source")).not.toBeInTheDocument();
  await act(async()=>{await client.invalidateQueries({queryKey:["industry-profile"]});});
  expect(screen.getByLabelText("Industry")).toHaveValue("OTHER");
  expect(screen.getByLabelText("Electricity (kWh/tonne of product)")).toHaveValue("3500");
});
it("blocks malformed values, preserves draft on 403 and prevents double submit",async()=>{
  mount();await screen.findByLabelText("Industry");change("Material loss (%)","100");save();
  expect(await screen.findByRole("alert")).toBeVisible();expect(organizationApi.updateIndustryProfile).not.toHaveBeenCalled();
  change("Material loss (%)","14");let reject!:(error:unknown)=>void;
  vi.mocked(organizationApi.updateIndustryProfile).mockImplementation(()=>new Promise((_r,j)=>{reject=j;}));
  save();save();await waitFor(()=>expect(organizationApi.updateIndustryProfile).toHaveBeenCalledTimes(1));
  await act(async()=>reject({status:403}));
  expect(screen.getByLabelText("Material loss (%)")).toHaveValue("14");expect(screen.getByRole("alert")).toBeVisible();
});
it("blocks editing when profile fails to load and can retry",async()=>{
  vi.mocked(organizationApi.industryProfile).mockRejectedValueOnce(new Error("offline"));mount();
  await screen.findByRole("alert");expect(screen.queryByLabelText("Industry")).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button",{name:"Retry"}));await screen.findByLabelText("Industry");
});
it("keeps a dirty draft visible when a background profile refresh fails",async()=>{
  mount();await screen.findByLabelText("Industry");
  change("Electricity (kWh/tonne of product)","3600");
  vi.mocked(organizationApi.industryProfile).mockRejectedValueOnce(new Error("offline"));
  await act(async()=>{await client.invalidateQueries({queryKey:["industry-profile"]});});
  await screen.findByText("Unable to refresh the profile. Your edits are preserved.");
  expect(screen.getByLabelText("Electricity (kWh/tonne of product)")).toHaveValue("3600");
  vi.mocked(organizationApi.industryProfile).mockResolvedValue(profile);
  await act(async()=>{await client.invalidateQueries({queryKey:["industry-profile"]});});
  expect(screen.getByLabelText("Electricity (kWh/tonne of product)")).toHaveValue("3600");
});
it("reports a successful save when hints fail and retries only the hint GET",async()=>{
  mount();await screen.findByLabelText("Industry");
  await screen.findByText("Test source");
  change("Electricity (kWh/tonne of product)","3500");
  vi.mocked(organizationApi.effectiveNorms).mockRejectedValue(new Error("offline"));save();
  await screen.findByText("Changes saved.");await screen.findByText("Unable to load applied norms.");
  expect(screen.queryByText("Test source")).not.toBeInTheDocument();
  const calls=vi.mocked(organizationApi.updateIndustryProfile).mock.calls.length;
  vi.mocked(organizationApi.effectiveNorms).mockResolvedValue(norms);
  fireEvent.click(screen.getByRole("button",{name:"Retry"}));await screen.findByText("Test source");
  expect(organizationApi.updateIndustryProfile).toHaveBeenCalledTimes(calls);
});
it.each(["VIEWER","SYSTEM_ADMIN"] as const)("makes %s read only",async role=>{
  login(role);mount();await screen.findByLabelText("Industry");
  expect(screen.getByLabelText("Industry")).toBeDisabled();expect(screen.queryByRole("button",{name:"Save changes"})).not.toBeInTheDocument();
});
it("ignores a late save after changing tenant",async()=>{
  const onSaved=vi.fn();let resolve!:(p:IndustryProfile)=>void;
  vi.mocked(organizationApi.updateIndustryProfile).mockImplementation(()=>new Promise(r=>{resolve=r;}));
  mount("settings",onSaved);await screen.findByLabelText("Industry");save();await waitFor(()=>expect(resolve).toBeTypeOf("function"));
  vi.mocked(organizationApi.industryProfile).mockResolvedValue({industry:"OTHER",norms:[]});
  act(()=>login("OWNER","org-two"));await waitFor(()=>expect(screen.getByLabelText("Industry")).toHaveValue("OTHER"));
  expect(screen.getByLabelText("Industry")).not.toBeDisabled();
  await act(async()=>resolve(profile));expect(onSaved).not.toHaveBeenCalled();expect(screen.queryByText("Changes saved.")).not.toBeInTheDocument();
});
it.each(["123456789012.123456","999999999999.999999"])("does not silently overwrite a pre-existing exact decimal %s",async value=>{
  vi.mocked(organizationApi.industryProfile).mockResolvedValue({industry:"TEXTILE",norms:[{metric:"ELECTRICITY_KWH_PER_T",value,unit:"kWh/t",note:"exact"}]} as unknown as IndustryProfile);
  mount();await screen.findByLabelText("Industry");
  expect(screen.getByLabelText("Electricity (kWh/tonne of product)")).toHaveValue(value);
  change("Material loss (%)","14");save();await screen.findByRole("alert");
  expect(organizationApi.updateIndustryProfile).not.toHaveBeenCalled();
});
it("shows source, assumption and translated labels",async()=>{
  mount();await screen.findByText("Test source");expect(screen.getByText("Assumption")).toBeVisible();
  await act(async()=>{await i18n.changeLanguage("vi");});expect(screen.getByLabelText("Ngành hoạt động")).toBeVisible();
});
