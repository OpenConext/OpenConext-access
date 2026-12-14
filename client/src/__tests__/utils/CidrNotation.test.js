import {expect, test} from 'vitest'
import {getNetworkInfo} from "../../utils/CidrNotation.js";

test("Test getNetworkInfo IPV4", () => {
    const networkInfo = getNetworkInfo("255.0.0.8", 16);
    expect(networkInfo).toEqual({
        broadcastAddress: "255.0.255.255",
        capacity: 65536,
        ipv4: true,
        networkAddress: "255.0.0.0",
        prefix: 16,
    });
});

test("Test getNetworkInfo IPV6", () => {
    const networkInfo = getNetworkInfo("2001:db8::1", 64);
    expect(networkInfo).toEqual({
        broadcastAddress: "2001:db8::ffff:ffff:ffff:ffff",
        capacity: 18446744073709552000,
        ipv4: false,
        networkAddress: "2001:db8::",
        prefix: 64,
    });
});

test("Test getNetworkInfo IPV6 compression of zero groups", () => {
    // zeros at the end
    expect(getNetworkInfo("2001:db8::", 32).networkAddress).toEqual("2001:db8::");
    expect(getNetworkInfo("2001:db8::", 32).broadcastAddress).toEqual("2001:db8:ffff:ffff:ffff:ffff:ffff:ffff");
    // zeros in the middle
    expect(getNetworkInfo("2001:db8:0:0:1:2:3:4", 128).networkAddress).toEqual("2001:db8::1:2:3:4");
    // the longest run of zeros is compressed
    expect(getNetworkInfo("2001:db8:0:0:1::", 128).networkAddress).toEqual("2001:db8:0:0:1::");
    // zeros at the start
    expect(getNetworkInfo("::1", 128).networkAddress).toEqual("::1");
    // only zeros
    expect(getNetworkInfo("2001:db8::", 0).networkAddress).toEqual("::");
    // a single zero group is not compressed
    expect(getNetworkInfo("2001:db8:0:1:1:1:1:1", 128).networkAddress).toEqual("2001:db8:0:1:1:1:1:1");
    // the first of two equally long runs is compressed
    expect(getNetworkInfo("2001:0:0:1:0:0:1:1", 128).networkAddress).toEqual("2001::1:0:0:1:1");
});
