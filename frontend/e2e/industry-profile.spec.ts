import { execFileSync } from "node:child_process";
import { randomUUID } from "node:crypto";
import { test, expect, type Page } from "@playwright/test";

const apiBase = process.env.LIVE_B1_API ?? "http://127.0.0.1:8082/api/v1";
const blank={industry:null,norms:[]};
async function session(page:Page,auth:unknown) {
  await page.addInitScript(auth=>{
    localStorage.setItem("ecotrace-auth",JSON.stringify({state:{...auth as object,sessionVersion:1},version:0}));
    localStorage.setItem("lang","en");localStorage.removeItem("ecotrace-context");
  },auth);
}
test("viewer can inspect B1 without writing (mocked API)",async({page})=>{
  await session(page,{accessToken:"mock",refreshToken:"mock",user:{id:"one",organizationId:"mock-org",role:"VIEWER"}});
  await page.route("**/api/v1/**",route=>route.fulfill({json:[]}));
  await page.route("**/api/v1/organizations/me/industry-profile",route=>route.fulfill({json:blank}));
  await page.route("**/api/v1/reconciliation/norms",route=>route.fulfill({json:{industry:null,norms:{},thresholds:{}}}));
  await page.goto("/settings");await page.getByRole("tab",{name:"Industry & norms"}).click();
  await expect(page.getByLabel("Industry",{exact:true})).toBeDisabled();
  await expect(page.getByRole("button",{name:"Save changes"})).toHaveCount(0);
  await expect(page.getByRole("tab",{name:"Organization",exact:true})).toHaveCount(0);
});

if(process.env.LIVE_B1 === "1") {
  test("onboarding and settings persist optional norms (live backend)",async({page,request})=>{
    expect(new URL(apiBase).hostname).toBe("127.0.0.1");
    const registration=await request.post(apiBase+"/auth/register",{data:{organizationName:"B1 browser demo",fullName:"B1 Demo",email:`b1-${randomUUID()}@example.test`,password:"LocalB1demo2026"}});
    expect(registration.status()).toBe(201);const auth=await registration.json();await session(page,auth);
    await page.goto("/onboarding");
    const industry=page.getByLabel("Industry",{exact:true});
    await expect(industry).toHaveValue("TEXTILE");await industry.focus();await page.keyboard.press("ArrowDown");await page.keyboard.press("Enter");await industry.selectOption("TEXTILE");
    await page.getByRole("button",{name:"Save & continue"}).click();await expect(page.getByLabel("Facility name")).toBeVisible();
    await page.goto("/settings");await page.getByRole("tab",{name:"Industry & norms"}).click();
    const electricity=page.getByLabel("Electricity (kWh/tonne of product)");const loss=page.getByLabel("Material loss (%)");
    await electricity.fill("3500");await loss.fill("12");await page.getByRole("button",{name:"Save changes"}).click();
    await expect(page.getByRole("status")).toContainText("Changes saved.");
    await page.reload();await page.getByRole("tab",{name:"Industry & norms"}).click();await expect(electricity).toHaveValue("3500");await expect(loss).toHaveValue("12");
    await page.screenshot({path:test.info().outputPath("b1-settings.png"),fullPage:true});
    await electricity.fill("");await page.getByRole("button",{name:"Save changes"}).click();await expect(page.getByRole("status")).toContainText("Changes saved.");
    const stored=await request.get(apiBase+"/organizations/me/industry-profile",{headers:{Authorization:`Bearer ${auth.accessToken}`}});
    expect(await stored.json()).toEqual({industry:"TEXTILE",norms:[{metric:"MATERIAL_LOSS_PCT",value:12,unit:"%"}]});
    await industry.selectOption("OTHER");await expect(page.getByText("Save this industry to view its applied norms.")).toBeVisible();
    await page.getByRole("button",{name:"Save changes"}).click();await expect(page.getByRole("status")).toContainText("Changes saved.");
    await expect(page.getByText("No default is available.",{exact:false})).toBeVisible();
    await page.goto("/onboarding");await expect(industry).toHaveValue("OTHER");await expect(electricity).toHaveValue("");await expect(loss).toHaveValue("12");
    await expect(page.locator("body")).toHaveJSProperty("scrollWidth",await page.locator("body").evaluate(el=>el.clientWidth));
    await page.screenshot({path:test.info().outputPath("b1-onboarding.png"),fullPage:true});
    // A valid pre-existing DB decimal must not be rounded by the browser's JSON parser.
    const exact='123456789012.123456';
    const seeded=await request.put(apiBase+"/organizations/me/industry-profile",{headers:{Authorization:`Bearer ${auth.accessToken}`,"Content-Type":"application/json"},data:'{"industry":"TEXTILE","norms":[{"metric":"ELECTRICITY_KWH_PER_T","value":'+exact+'}]}'});
    expect(seeded.status()).toBe(200);await page.reload();await expect(electricity).toHaveValue(exact);
    await loss.fill("14");await page.getByRole("button",{name:"Save & continue"}).click();await expect(page.getByRole("alert")).toBeVisible();
    const unchanged=await request.get(apiBase+"/organizations/me/industry-profile",{headers:{Authorization:`Bearer ${auth.accessToken}`}});
    expect(await unchanged.text()).toContain(exact);
  });

  if(process.env.B1_DEMO_CONTAINER === "ecotrace-b1-demo-db") {
    test("EDITOR writes, VIEWER and SYSTEM_ADMIN get 403 (live isolated DB fixture)",async({page,request})=>{
      expect(new URL(apiBase).hostname).toBe("127.0.0.1");
      for(const role of ["EDITOR","VIEWER","SYSTEM_ADMIN"]){
        const email=`b1-role-${randomUUID()}@example.test`,password="LocalB1demo2026";
        const registered=await request.post(apiBase+"/auth/register",{data:{organizationName:"B1 role demo",fullName:"B1 role",email,password}});
        expect(registered.status()).toBe(201);const original=await registered.json();
        // This fixture is permitted only on the explicitly named disposable B1 database.
        expect(original.user.id).toMatch(/^[0-9a-f-]{36}$/);
        execFileSync("docker",["exec","ecotrace-b1-demo-db","psql","-U","b1_demo","-d","b1_demo","-v","ON_ERROR_STOP=1","-c",`UPDATE app_user SET role='${role}' WHERE id='${original.user.id}'`],{stdio:"pipe"});
        const login=await request.post(apiBase+"/auth/login",{data:{email,password}});expect(login.status()).toBe(200);const auth=await login.json();
        const headers={Authorization:`Bearer ${auth.accessToken}`};
        const read=await request.get(apiBase+"/organizations/me/industry-profile",{headers});expect(read.status()).toBe(200);
        const write=await request.put(apiBase+"/organizations/me/industry-profile",{headers,data:{industry:"TEXTILE",norms:[]}});expect(write.status()).toBe(role==="EDITOR"?200:403);
        await session(page,auth);await page.goto("/settings");await page.getByRole("tab",{name:"Industry & norms"}).click();
        await expect(page.getByLabel("Industry",{exact:true})).toBeEnabled({enabled:role==="EDITOR"});
      }
    });
  }
}
