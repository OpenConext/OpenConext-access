import {expect, test} from 'vitest'
import {connectWithoutInteraction, refusedToSign} from "../../utils/Manage";

const user = {identityProvider: {data: {metaDataFields: {"coin:institution_guid": "guid"}}}};

test("Test refusedToSign", () => {
    expect(refusedToSign({"coin:contractual_base": "Refused to sign"})).toEqual(true);
    expect(refusedToSign({"coin:contractual_base": "AO"})).toEqual(false);
    expect(refusedToSign({})).toEqual(false);
});

test("Test connectWithoutInteraction", () => {
    expect(connectWithoutInteraction({}, user)).toEqual(false);
    expect(connectWithoutInteraction({}, user, true)).toEqual(true);
    expect(connectWithoutInteraction({"coin:institution_guid": "guid"}, user)).toEqual(true);
    expect(connectWithoutInteraction({"coin:dashboard_connect_option": "connect_no_interaction_no_email"}, user)).toEqual(true);
});

test("Test connectWithoutInteraction refused to sign", () => {
    const metaData = {
        "coin:contractual_base": "Refused to sign",
        "coin:dashboard_connect_option": "connect_no_interaction_no_email",
        "coin:institution_guid": "guid",
    };
    expect(connectWithoutInteraction(metaData, user, true)).toEqual(false);
});
