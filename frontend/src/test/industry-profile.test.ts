import { createElement } from "react";
import { act, renderHook, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { buildIndustryProfileRequest } from "@/lib/industryProfile";
import { useIndustryProfile } from "@/queries/useIndustryProfile";
import { organizationApi } from "@/api/organization";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, IndustryProfile } from "@/types/domain";

const saved: IndustryProfile = {industry:"STEEL",norms:[
  {metric:"ELECTRICITY_KWH_PER_T",value:2500,unit:"kWh/t",note:"kept"},
  {metric:"MATERIAL_LOSS_PCT",value:12,unit:"%",note:"loss"},
]};
const draft = {industry:"TEXTILE" as const,electricity:"0",materialLoss:""};
afterEach(() => {vi.restoreAllMocks();useAuthStore.getState().logout();});
it("sends zero, removes blank override and preserves the remaining note", () => {
  expect(buildIndustryProfileRequest(draft,saved)).toEqual({industry:"TEXTILE",norms:[
    {metric:"ELECTRICITY_KWH_PER_T",value:0,note:"kept"},
  ]});
});
it.each(["-1","NaN","Infinity","1e3","1000000000000","0.0000001","999999999999.999999"])("rejects invalid or lossy electricity %s", electricity => {
  expect(() => buildIndustryProfileRequest({...draft,electricity},saved)).toThrow();
});
it.each(["100","99.999999999","-1"])("rejects invalid material loss %s", materialLoss => {
  expect(() => buildIndustryProfileRequest({...draft,materialLoss},saved)).toThrow();
});
it("accepts exact decimal bounds and omits both empty fields", () => {
  expect(buildIndustryProfileRequest({...draft,electricity:" 3500.000000 ",materialLoss:"99.999999"},saved).norms)
    .toEqual([{metric:"ELECTRICITY_KWH_PER_T",value:3500,note:"kept"},{metric:"MATERIAL_LOSS_PCT",value:99.999999,note:"loss"}]);
  expect(buildIndustryProfileRequest({...draft,electricity:""},saved).norms).toEqual([]);
});
it("isolates a late response after logout and login to the same tenant", async () => {
  const session = {accessToken:"not-a-real-token",refreshToken:"local",user:{id:"one",organizationId:"org",role:"OWNER"}} as AuthResponse;
  useAuthStore.getState().setSession(session);
  let finish!: (value:IndustryProfile)=>void;
  vi.spyOn(organizationApi,"industryProfile").mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve;}))
    .mockResolvedValue({industry:"TEXTILE",norms:[]});
  vi.spyOn(organizationApi,"effectiveNorms").mockResolvedValue({industry:"TEXTILE",norms:{},thresholds:{}});
  const client=new QueryClient({defaultOptions:{queries:{retry:false}}});
  const {result,unmount}=renderHook(()=>useIndustryProfile(),{wrapper:({children})=>createElement(QueryClientProvider,{client},children)});
  await waitFor(()=>expect(typeof finish).toBe("function"));
  act(()=>{useAuthStore.getState().logout();useAuthStore.getState().setSession(session);});
  await waitFor(()=>expect(result.current.profileQuery.data?.industry).toBe("TEXTILE"));
  await act(async()=>finish(saved));
  expect(result.current.profileQuery.data?.industry).toBe("TEXTILE");
  unmount();client.clear();
});
