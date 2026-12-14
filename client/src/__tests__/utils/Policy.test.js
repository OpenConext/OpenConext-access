// @vitest-environment jsdom
import {expect, test} from 'vitest'
import I18n from "../../locale/I18n";
import {policyBreakDowwn, policyDesscription, policyTemplateRegular} from "../../utils/Policy";

I18n.locale = "en";

const allowedAttributes = [{value: "urn:mace:dir:attribute-def:eduPersonAffiliation", label: "Edu person affiliation"}];

const regPolicy = (attributes, cidrNotations, allAttributesMustMatch = true) => ({
    data: {
        type: "reg",
        allAttributesMustMatch,
        attributes,
        cidrNotations,
        identityProviderIds: [{name: "https://idp"}],
        serviceProviderIds: [{name: "https://sp"}]
    }
});

const staff = [{name: "urn:mace:dir:attribute-def:eduPersonAffiliation", value: "staff"}];
const cidrNotations = [{ipAddress: "192.168.0.0", prefix: 24}, {ipAddress: "2001:db8::", prefix: 32}];

test("Regular policy template has no IP ranges", () => {
    expect(policyTemplateRegular("https://idp").data.cidrNotations).toEqual([]);
});

test("Regular policy breakdown with attributes and IP ranges", () => {
    const res = policyBreakDowwn(allowedAttributes, regPolicy(staff, cidrNotations), "If", "or", "and");
    expect(res).toEqual([
        "If Edu person affiliation = 'staff'",
        "and",
        "If IP in 192.168.0.0/24, 2001:db8::/32"
    ]);
});

test("Regular policy breakdown with IP ranges only", () => {
    const res = policyBreakDowwn(allowedAttributes, regPolicy([], cidrNotations), "If", "or", "and");
    expect(res).toEqual(["If IP in 192.168.0.0/24, 2001:db8::/32"]);
});

test("Regular policy breakdown without IP ranges is unchanged", () => {
    const policy = regPolicy(staff, undefined);
    delete policy.data.cidrNotations;
    const res = policyBreakDowwn(allowedAttributes, policy, "If", "or", "and");
    expect(res).toEqual(["If Edu person affiliation = 'staff'"]);
});

test("Regular policy description with IP ranges", () => {
    const res = policyDesscription(allowedAttributes, regPolicy(staff, cidrNotations, false), "if", "or", "or", "Allowed");
    expect(res).toEqual("Allowed if Edu person affiliation = 'staff' or if IP in 192.168.0.0/24, 2001:db8::/32.");
});
