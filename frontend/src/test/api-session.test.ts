import { act, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { api } from "@/api/client";
import { organizationApi } from "@/api/organization";
import { useAuthStore } from "@/stores/authStore";
import type { AuthResponse } from "@/types/domain";

function login(name:string) {useAuthStore.getState().setSession({accessToken:name,refreshToken:`refresh-${name}`,user:{id:name,organizationId:name,role:"OWNER"}} as AuthResponse);}
afterEach(()=>{vi.unstubAllGlobals();useAuthStore.getState().logout();});
it("preserves original decimal lexemes in the industry profile read boundary",async()=>{
  const body=JSON.stringify({industry:"TEXTILE",norms:[{metric:"ELECTRICITY_KWH_PER_T",value:"RAW",unit:"kWh/t",note:'value: 27 and "value":123'}]}).replace('"RAW"',"123456789012.123456");
  login("A");vi.stubGlobal("fetch",async()=>new Response(body));
  const result=await organizationApi.industryProfile();
  expect(result.norms[0].value).toBe("123456789012.123456");
  expect(result.norms[0].note).toBe('value: 27 and "value":123');
});
it("still refreshes once for concurrent requests within the same session",async()=>{
  login("A");let refreshed=0;let finish!:(response:Response)=>void;
  vi.stubGlobal("fetch",async(url:string,init:RequestInit)=>{
    if(url.endsWith("/auth/refresh")){refreshed++;return new Promise<Response>(resolve=>{finish=resolve;});}
    return (init.headers as Record<string,string>).Authorization==="Bearer A-new"
      ? Response.json({ok:true}) : new Response(null,{status:401});
  });
  const one=api("/one"),two=api("/two");await waitFor(()=>expect(finish).toBeTypeOf("function"));
  finish(Response.json({accessToken:"A-new",refreshToken:"refresh-A-new"}));
  expect(await Promise.all([one,two])).toEqual([{ok:true},{ok:true}]);expect(refreshed).toBe(1);
});
it("does not replay an old tenant PUT with the new tenant's credentials",async()=>{
  login("A");let finish!:(response:Response)=>void;const writes:string[]=[];
  vi.stubGlobal("fetch",async(url:string,init:RequestInit)=>{
    const token=(init.headers as Record<string,string>).Authorization;
    if(url.endsWith("/auth/refresh"))return Response.json({accessToken:"B",refreshToken:"refresh-B"});
    if(token==="Bearer A")return new Promise<Response>(resolve=>{finish=resolve;});
    if(init.method==="PUT")writes.push(token);
    return Response.json({industry:"TEXTILE",norms:[]});
  });
  const pending=organizationApi.updateIndustryProfile({industry:"TEXTILE",norms:[]});
  const result=expect(pending).rejects.toMatchObject({code:"SESSION_CHANGED"});
  login("B");finish(new Response(null,{status:401}));await result;
  expect(writes).toEqual([]);expect(useAuthStore.getState().accessToken).toBe("B");
});
it.each([true,false])("an old pending refresh cannot replace or clear a newer login (success=%s)",async success=>{
  login("A");let finish!:(response:Response)=>void;
  vi.stubGlobal("fetch",async(url:string)=>url.endsWith("/auth/refresh")
    ? new Promise<Response>(resolve=>{finish=resolve;}) : new Response(null,{status:401}));
  const pending=api("/organizations/me/industry-profile");
  const result=expect(pending).rejects.toMatchObject({code:"SESSION_CHANGED"});
  await waitFor(()=>expect(finish).toBeTypeOf("function"));
  act(()=>login("B"));finish(success?Response.json({accessToken:"A-new",refreshToken:"refresh-A-new"}):new Response(null,{status:401}));
  await result;expect(useAuthStore.getState().accessToken).toBe("B");expect(useAuthStore.getState().refreshToken).toBe("refresh-B");
});
