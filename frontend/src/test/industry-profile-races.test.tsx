import { createElement } from "react";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { onlineManager, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { useIndustryProfile } from "@/queries/useIndustryProfile";
import { organizationApi } from "@/api/organization";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse, EffectiveNorms, IndustryProfile } from "@/types/domain";
const old:IndustryProfile={industry:"TEXTILE",norms:[{metric:"ELECTRICITY_KWH_PER_T",value:100,unit:"kWh/t",note:null}]};
const fresh:IndustryProfile={...old,norms:[{...old.norms[0],value:3500}]};
const applied:EffectiveNorms={industry:"TEXTILE",norms:{ELECTRICITY_KWH_PER_T:{min:3000,typical:3500,max:4000,unit:"kWh/t",origin:"ORGANIZATION",source:"saved",assumption:false}},thresholds:{}};
let client:QueryClient;
const login=(org:string)=>useAuthStore.getState().setSession({accessToken:org,refreshToken:org,user:{id:org,organizationId:org,role:"OWNER"}} as AuthResponse);
function mount(){client=new QueryClient({defaultOptions:{queries:{retry:false}}});return renderHook(()=>useIndustryProfile(),{wrapper:({children})=>createElement(QueryClientProvider,{client},children)});}
beforeEach(()=>{login("A");vi.spyOn(organizationApi,"industryProfile").mockResolvedValue(old);vi.spyOn(organizationApi,"effectiveNorms").mockResolvedValue(applied);vi.spyOn(organizationApi,"updateIndustryProfile").mockResolvedValue(fresh);});
afterEach(()=>{cleanup();client?.clear();onlineManager.setOnline(true);vi.restoreAllMocks();useAuthStore.getState().logout();});
it("does not let an old background profile read replace the successful PUT",async()=>{
  const {result}=mount();await waitFor(()=>expect(result.current.profileQuery.isSuccess).toBe(true));
  let finish!:(value:IndustryProfile)=>void;
  vi.mocked(organizationApi.industryProfile).mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve;}));
  act(()=>{void client.invalidateQueries({queryKey:["industry-profile"]});});
  await waitFor(()=>expect(finish).toBeTypeOf("function"));
  await act(async()=>{await result.current.saveMutation.mutateAsync({body:{industry:"TEXTILE",norms:[]},session:result.current.session});});
  await act(async()=>finish(old));
  await waitFor(()=>expect(result.current.profileQuery.isFetching).toBe(false));
  expect(result.current.profileQuery.data?.norms[0].value).toBe(3500);
});
it("replaces an initial pending norms read after a successful save",async()=>{
  let finish!:(value:EffectiveNorms)=>void;
  vi.mocked(organizationApi.effectiveNorms).mockImplementationOnce(()=>new Promise(resolve=>{finish=resolve;}));
  const {result}=mount();await waitFor(()=>expect(result.current.profileQuery.isSuccess).toBe(true));
  await act(async()=>{await result.current.saveMutation.mutateAsync({body:{industry:"TEXTILE",norms:[]},session:result.current.session});});
  await act(async()=>finish({...applied,norms:{}}));
  await waitFor(()=>expect(result.current.normsQuery.isFetching).toBe(false));
  expect(result.current.normsQuery.data?.norms.ELECTRICITY_KWH_PER_T?.typical).toBe(3500);
});
it("rejects an offline queued write when a different session reconnects",async()=>{
  const {result}=mount();await waitFor(()=>expect(result.current.profileQuery.isSuccess).toBe(true));
  onlineManager.setOnline(false);let pending!:Promise<unknown>;
  act(()=>{pending=result.current.saveMutation.mutateAsync({body:{industry:"TEXTILE",norms:[]},session:result.current.session});});
  const rejected=expect(pending).rejects.toMatchObject({code:"SESSION_CHANGED"});
  await waitFor(()=>expect(result.current.saveMutation.isPaused).toBe(true));
  act(()=>{login("B");onlineManager.setOnline(true);});await rejected;
  expect(organizationApi.updateIndustryProfile).not.toHaveBeenCalled();
});
