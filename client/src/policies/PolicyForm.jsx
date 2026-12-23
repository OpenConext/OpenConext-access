import "./PolicyForm.scss";
import React, {Fragment, useEffect, useState} from "react";
import {Badge, Button, RadioGroup, RadioGroupItem} from "@surfnet/curve-react";
import I18n from "../locale/I18n.js";
import InputField from "../components/InputField.jsx";
import {useAppStore} from "../stores/AppStore.js";
import {useShallow} from "zustand/react/shallow";
import {useNavigate} from "react-router";
import {deletePolicy, newPolicy, rolesSummary, uniquePolicyName, updatePolicy} from "../api/index.js";
import {isEmpty, splitListSemantically, sanitize} from "../utils/Utils.js";
import ErrorIndicator from "../components/ErrorIndicator.jsx";
import SelectField from "../components/SelectField.jsx";
import {
    defaultAttributes,
    flatMapByValues,
    INVITE_ROLE_ATTRIBUTE,
    policyDesscription,
    policyTemplateRegular,
    policyTemplateStepUp,
    policyTypes
} from "../utils/Policy.js";
import {getNetworkInfo} from "../utils/CidrNotation.js";
import {TrashIcon, ArrowLeftIcon} from "@phosphor-icons/react";
import HelpIcon from "../components/HelpIcon.jsx";
import ConfirmationDialog from "../components/ConfirmationDialog.jsx";


export const PolicyForm = ({
                               policy,
                               setPolicy,
                               isExistingPolicy,
                               currentOrganization,
                               originalName,
                               refreshPolicies,
                               serviceProviderOptions,
                               returnToApplication
                           }) => {

    const navigate = useNavigate();
    const [initial, setInitial] = useState(true);
    const [duplicatePolicyName, setDuplicatePolicyName] = useState(false);
    const [confirmation, setConfirmation] = useState({});
    const [attributeValueErrors, setAttributeValueErrors] = useState({});
    const [cidrErrors, setCidrErrors] = useState({});
    // Invite roles are fetched lazily, once, the first time the role attribute is used
    const [inviteRoles, setInviteRoles] = useState(null);
    const [inviteRolesRequested, setInviteRolesRequested] = useState(false);

    const isStep = policy.data.type === policyTypes.step;

    const conditionalOptions = ["any", "all"].map(name => ({value: name, label: I18n.t(`policies.form.${name}`)}));
    const negatedConditionalOptions = ["any", "none"].map(name => ({
        value: name,
        label: I18n.t(`policies.form.${name}`)
    }));
    const negatedOptions = ["any", "none"].map(name => ({value: name, label: I18n.t(`policies.form.${name}`)}));
    const orOptions = ["and", "or"].map(name => ({value: name, label: I18n.t(`policies.form.${name}`)}));

    // Reg-only options
    const accessOptions = ["allow", "deny"].map(name => ({value: name, label: I18n.t(`policies.form.${name}`)}));

    const {setFlash, allowedAttributes, config} = useAppStore(useShallow(state => ({
        setFlash: state.setFlash,
        allowedAttributes: state.allowedAttributes,
        config: state.config
    })));

    // LoA level options derived from config.acrValues
    const loaOptions = (config.acrValues || []).map(uri => {
        const suffix = uri.split("/").pop();
        const label = suffix.replace("loa", "LOA ");
        return {value: uri, label: I18n.t("appAccess.requireLoa", {level: label})};
    });

    const internalUpdatePolicy = updates => {
        setPolicy({...policy, data: {...policy.data, ...updates}});
    };

    // Switching type before a policy is persisted starts from a clean template,
    // since "reg" and "step" policies have incompatible data shapes (e.g. attributes
    // vs loas). Once a policy has an id it's persisted and the type is locked.
    const changePolicyType = newType => {
        if (newType === policy.data.type) {
            return;
        }
        const identityProviderEntityId = currentOrganization.identityProvider.data.entityid;
        const freshPolicy = newType === policyTypes.step ?
            policyTemplateStepUp(identityProviderEntityId) : policyTemplateRegular(identityProviderEntityId);
        setPolicy(freshPolicy);
        setInitial(true);
        setDuplicatePolicyName(false);
        setAttributeValueErrors({});
        setCidrErrors({});
    };

    const internalUpdateLoa = updates => {
        const loas = [...policy.data.loas];
        loas[0] = {...loas[0], ...updates};
        setPolicy({...policy, data: {...policy.data, loas}});
    };

    const loa = isStep ? policy.data.loas[0] : null;

    // Step policies have IP ranges per LoA, regular policies have them at the top level
    const cidrNotations = (isStep ? loa.cidrNotations : policy.data.cidrNotations) || [];
    const updateCidrNotations = newCidrs => isStep ?
        internalUpdateLoa({cidrNotations: newCidrs}) : internalUpdatePolicy({cidrNotations: newCidrs});

    // Default LoA level to first acrValue (loa1.5) for new step-up policies
    if (isStep && isEmpty(loa.level) && loaOptions.length > 0) {
        loa.level = loaOptions[0].value;
    }

    const policyNameChanged = e => {
        const name = e.target.value;
        internalUpdatePolicy({name: name});
        setDuplicatePolicyName(false);
    };

    const validatePolicyName = e => {
        const name = e.target.value.trim();
        if (!isEmpty(name) && name !== originalName) {
            uniquePolicyName(name, currentOrganization.id).then(res => {
                setDuplicatePolicyName(res.length > 0);
            });
        }
    };

    const doDeletePolicy = (confirmationRequired, policy) => {
        if (confirmationRequired) {
            setConfirmation({
                open: true,
                cancel: () => setConfirmation({open: false}),
                action: () => doDeletePolicy(false, policy),
                question: I18n.t("appAccess.confirmation.deleteQuestion"),
                okButton: I18n.t("forms.delete")
            });
        } else {
            deletePolicy(policy, currentOrganization.id)
                .then(() => {
                    setConfirmation({});
                    refreshPolicies();
                    setFlash(I18n.t("appAccess.flash.deleted", {
                        name: policy.data.name
                    }));
                });
        }
    };

    // --- Reg: attribute functions ---

    const attributeSelected = (option, index) => {
        const newAttributes = [...policy.data.attributes];
        newAttributes[index] = {name: option.value, value: []};
        ensureInviteRoles(option.value);
        internalUpdatePolicy({attributes: newAttributes});
    };

    const attributeAdded = option => {
        const newAttributes = [...policy.data.attributes];
        newAttributes.push({name: option.value, value: []});
        ensureInviteRoles(option.value);
        internalUpdatePolicy({attributes: defaultAttributes(newAttributes)});
    };

    const attributeDeleted = index => {
        const deletedAttribute = policy.data.attributes[index];
        delete attributeValueErrors[deletedAttribute.name];
        setAttributeValueErrors({...attributeValueErrors});

        const filteredAttributes = policy.data.attributes.filter((item, i) => i !== index);
        // With IP ranges the rule is valid without attributes, so the last attribute may go
        const newAttributes = cidrNotations.length > 0 ? filteredAttributes : defaultAttributes(filteredAttributes);
        internalUpdatePolicy({attributes: newAttributes});
    };

    const ensureInviteRoles = attributeName => {
        if (attributeName !== INVITE_ROLE_ATTRIBUTE || inviteRolesRequested) {
            return;
        }
        setInviteRolesRequested(true);
        rolesSummary(currentOrganization.id)
            .then(res => setInviteRoles(res))
            .catch(() => setInviteRolesRequested(false));
    };

    // Existing policies using the role attribute need the roles to validate their current values
    const usesRoleAttribute = [...policy.data.attributes, ...(isStep ? loa.attributes : [])]
        .some(attr => attr.name === INVITE_ROLE_ATTRIBUTE);
    useEffect(() => {
        if (usesRoleAttribute) {
            ensureInviteRoles(INVITE_ROLE_ATTRIBUTE);
        }
    }, [usesRoleAttribute]);// eslint-disable-line react-hooks/exhaustive-deps

    const roleOptions = (inviteRoles || []).map(role => ({value: role.urn, label: role.name, description: role.urn}));

    // The current values of a role attribute are unavailable if they are not in the Invite roles
    const roleValuesUnavailable = attribute => attribute.name === INVITE_ROLE_ATTRIBUTE && inviteRoles !== null && Array.isArray(attribute.value) &&
        attribute.value.some(val => !roleOptions.some(option => option.value === val.value));

    const hasRoleValuesUnavailable = [...policy.data.attributes, ...(isStep ? loa.attributes : [])]
        .some(roleValuesUnavailable);

    // Submit flattens the attributes in place, so the value can briefly be a plain string while navigating away
    const attributeValueFor = attribute => attribute.name === INVITE_ROLE_ATTRIBUTE && Array.isArray(attribute.value) ?
        attribute.value.map(val => roleOptions.find(option => option.value === val.value) || val) : attribute.value;

    const enumOptionsFor = (attributeName) => {
        if (attributeName === INVITE_ROLE_ATTRIBUTE) {
            return roleOptions;
        }
        const attr = allowedAttributes.find(a => a.value === attributeName);
        if (!attr?.enum) return null;
        const match = attr.validationRegex.match(/^\^\(([^)]+)\)\$$/);
        if (!match) return null;
        return match[1].split("|").map(v => ({value: v, label: v}));
    };

    const attributeValueChanged = (values, index) => {
        const newAttributes = [...policy.data.attributes];
        const attribute = newAttributes[index];
        attribute.value = values;
        internalUpdatePolicy({attributes: newAttributes});
        const allowedAttr = allowedAttributes.find(attr => attr.value === attribute.name);
        if (!allowedAttr?.enum && attribute.name !== INVITE_ROLE_ATTRIBUTE) {
            const regex = new RegExp(allowedAttr.validationRegex);
            const invalidValues = values
                .map(value => value.value)
                .filter(value => !regex.test(value));
            setAttributeValueErrors({...attributeValueErrors, [attribute.name]: invalidValues});
        }
    };

    const denyRuleToggle = val => {
        const denyRule = val === "deny";
        const newAttributes = denyRule ? policy.data.attributes
                .filter(attr => allowedAttributes.some(option => option.allowedInDenyRule && option.value === attr.name))
            : [...policy.data.attributes];
        internalUpdatePolicy({
            denyRule: denyRule,
            attributes: cidrNotations.length > 0 ? newAttributes : defaultAttributes(newAttributes)
        });
    };

    // --- Step: attribute functions (operate on loas[0].attributes) ---

    const stepAttributeSelected = (option, index) => {
        const newAttributes = [...loa.attributes];
        newAttributes[index] = {name: option.value, value: [], negated: false};
        ensureInviteRoles(option.value);
        internalUpdateLoa({attributes: newAttributes});
    };

    const stepAttributeAdded = () => {
        const newAttributes = [...loa.attributes];
        newAttributes.push({name: "", value: [], negated: false});
        internalUpdateLoa({attributes: defaultAttributes(newAttributes)});
    };

    const stepAttributeDeleted = index => {
        const deletedAttribute = loa.attributes[index];
        if (deletedAttribute.name) {
            delete attributeValueErrors[deletedAttribute.name];
            setAttributeValueErrors({...attributeValueErrors});
        }

        const filteredAttributes = loa.attributes.filter((item, i) => i !== index);
        internalUpdateLoa({attributes: filteredAttributes});
    };

    const stepAttributeValueChanged = (values, index) => {
        const newAttributes = [...loa.attributes];
        const attribute = newAttributes[index];
        attribute.value = values;
        internalUpdateLoa({attributes: newAttributes});
        const allowedAttr = allowedAttributes.find(attr => attr.value === attribute.name);
        if (allowedAttr && !allowedAttr.enum && attribute.name !== INVITE_ROLE_ATTRIBUTE) {
            const regex = new RegExp(allowedAttr.validationRegex);
            const invalidValues = values
                .map(value => value.value)
                .filter(value => !regex.test(value));
            setAttributeValueErrors({...attributeValueErrors, [attribute.name]: invalidValues});
        }
    };

    const stepAttributeNegatedChanged = (index) => {
        const newAttributes = [...loa.attributes];
        newAttributes[index] = {...newAttributes[index], negated: !newAttributes[index].negated};
        internalUpdateLoa({attributes: newAttributes});
    };

    // --- CIDR functions (step and reg) ---

    const cidrAdded = () => {
        const newCidrs = [...cidrNotations];
        newCidrs.push({ipAddress: "", prefix: 24, ipInfo: null});
        updateCidrNotations(newCidrs);
    };

    const cidrDeleted = index => {
        const newErrors = {...cidrErrors};
        delete newErrors[index];
        setCidrErrors(newErrors);

        const newCidrs = cidrNotations.filter((_, i) => i !== index);
        if (!isStep && newCidrs.length === 0) {
            // Without IP ranges a regular rule needs an attribute row again
            internalUpdatePolicy({cidrNotations: newCidrs, attributes: defaultAttributes(policy.data.attributes)});
        } else {
            updateCidrNotations(newCidrs);
        }
    };

    const cidrChanged = (index, field, value) => {
        const newCidrs = [...cidrNotations];
        const entry = {...newCidrs[index]};
        entry[field] = field === "prefix" ? parseInt(value, 10) || 0 : value;
        newCidrs[index] = entry;
        updateCidrNotations(newCidrs);
    };

    const cidrBlurred = (index) => {
        const newCidrs = [...cidrNotations];
        const entry = {...newCidrs[index]};
        const newWarnings = {...cidrErrors};
        delete newWarnings[index];

        if (!isEmpty(entry.ipAddress)) {
            const isIPv6 = entry.ipAddress.includes(":");
            const minPrefix = isIPv6 ? 32 : 8;
            const maxPrefix = isIPv6 ? 128 : 32;

            // Clamp prefix to valid range
            if (entry.prefix < minPrefix) {
                entry.prefix = minPrefix;
            } else if (entry.prefix > maxPrefix) {
                entry.prefix = maxPrefix;
            }

            try {
                entry.ipInfo = getNetworkInfo(entry.ipAddress, entry.prefix);
            } catch {
                entry.ipInfo = null;
                newWarnings[index] = I18n.t("appAccess.invalidIp");
            }
        } else {
            entry.ipInfo = null;
        }

        newCidrs[index] = entry;
        setCidrErrors(newWarnings);
        updateCidrNotations(newCidrs);
        return true;
    };

    // --- Validation ---

    const hasValidAttributes = () => policy.data.attributes.some(attr => !isEmpty(attr.name) && !isEmpty(attr.value));

    const isValid = () => {
        const allAttributesValuesValid = Object.values(attributeValueErrors).every(values => isEmpty(values));
        const hasCidrErrors = Object.values(cidrErrors).some(v => !isEmpty(v));
        const cidrsValid = !hasCidrErrors && cidrNotations.every(c => {
            if (isEmpty(c.ipAddress)) return false;
            const isIPv6 = c.ipAddress.includes(":");
            const minPrefix = isIPv6 ? 32 : 8;
            const maxPrefix = isIPv6 ? 128 : 32;
            return c.prefix >= minPrefix && c.prefix <= maxPrefix;
        });

        if (isStep) {
            const hasLoaLevel = !isEmpty(loa.level);
            return !isEmpty(policy.data.name) && !duplicatePolicyName && hasLoaLevel
                && allAttributesValuesValid && cidrsValid;
        }

        // Reg validation: at least one attribute with values or one IP range
        const required = ["name", "denyAdvice", "denyAdviceNl"];
        return required.every(attr => !isEmpty(policy.data[attr])) && !duplicatePolicyName && allAttributesValuesValid
            && cidrsValid && (hasValidAttributes() || cidrNotations.length > 0);
    };

    // --- Submit ---

    const submit = () => {
        setInitial(false);

        if (isValid()) {
            const promise = isExistingPolicy ? updatePolicy : newPolicy;

            if (isStep) {
                // Flatten step attributes
                const flatAttrs = flatMapByValues([...loa.attributes]);
                const loas = [...policy.data.loas];
                loas[0] = {...loas[0], attributes: flatAttrs};
                policy.data.loas = loas;
                policy.data.description = policyDesscription(
                    allowedAttributes,
                    policy,
                    null,
                    I18n.t("forms.or"),
                    null,
                    null
                );
            } else {
                // Reg: flatten attributes and generate description
                policy.data.attributes = flatMapByValues([...policy.data.attributes]);
                policy.data.description = policyDesscription(
                    allowedAttributes,
                    policy,
                    I18n.t(`appAccess.breakdown.${policy.data.denyRule ? "when" : "if"}`).toLowerCase(),
                    I18n.t("forms.or"),
                    I18n.t(`forms.${policy.data.allAttributesMustMatch ? "and" : "or"}`),
                    I18n.t(`appAccess.breakdown.${policy.data.denyRule ? "deny" : "allow"}DescriptionPrefix`, {
                        idp: policy.data.identityProviderIds[0].name, sp: policy.data.serviceProviderIds[0].name
                    })
                );
            }

            promise(policy, currentOrganization.id)
                .then(res => {
                    setFlash(I18n.t(`appAccess.flash.${isExistingPolicy ? "updated" : "created"}`, {name: res.data.name}));
                    if (returnToApplication) {
                        // Came from the application detail page (not the policies overview) -
                        // go back there instead of to /rules/overview, landing on the tab
                        // that manages this policy type (step-up policies live under Assurance).
                        navigate(`/application-detail/${returnToApplication.manageType}/${returnToApplication.manageId}/access`);
                    } else {
                        refreshPolicies();
                    }
                });
        }
    };

    const renderPolicyTypeSection = () => (
        <div className="policy-type-field">
            <label className="stand-alone">{I18n.t("policies.policyChoices.typeLabel")}</label>
            {isExistingPolicy ?
                <Badge variant="outline" className="policy-type-badge">
                    {I18n.t(`policies.policyChoices.${isStep ? "stepTitle" : "regTitle"}`)}
                </Badge> :
                <RadioGroup value={policy.data.type}
                            onValueChange={changePolicyType}
                            className="radio-options-group column">
                    {[policyTypes.reg, policyTypes.step].map(type =>
                        <div className="radio-item policy-type-option" key={type}>
                            <RadioGroupItem value={type} id={`policy-type-${type}`}/>
                            <label htmlFor={`policy-type-${type}`}>
                                <p className="primary-label-radio-option">
                                    {I18n.t(`policies.policyChoices.${type === policyTypes.step ? "stepTitle" : "regTitle"}`)}
                                </p>
                                <p>
                                    {I18n.t(`policies.policyChoices.${type === policyTypes.step ? "stepInfo" : "regInfo"}`)}
                                </p>
                            </label>
                        </div>)}
                </RadioGroup>}
        </div>
    );

    const renderNameSection = () => (
        <>
            <InputField name={I18n.t("appAccess.targetGroup")}
                        value={policy.data.name}
                        required={true}
                        onBlur={validatePolicyName}
                        error={!initial && isEmpty(policy.data.name) || duplicatePolicyName}
                        placeholder={I18n.t("appAccess.placeholderTargetGroup")}
                        onChange={policyNameChanged}
            />
            {(!initial && isEmpty(policy.data.name)) &&
                <ErrorIndicator adjustMargin={true}
                                msg={I18n.t("forms.required", {name: I18n.t("appAccess.targetGroup")})}/>}
            {duplicatePolicyName &&
                <ErrorIndicator adjustMargin={true}
                                msg={I18n.t("appAccess.duplicateName", {name: policy.data.name})}/>}
        </>
    );

    const renderServiceProviders = () => (
        <>
            <label className="stand-alone">{I18n.t("policies.serviceProviders")}</label>
            <div className="row-service-providers">
                <SelectField value={policy.data.serviceProvidersNegated ? negatedOptions[1] : negatedOptions[0]}
                             required={true}
                             onChange={() => internalUpdatePolicy({serviceProvidersNegated: !policy.data.serviceProvidersNegated})}
                             className="any-of-service-providers"
                             options={negatedOptions}/>
                <SelectField
                    value={serviceProviderOptions.filter(option => policy.data.serviceProviderIds.some(sp => sp.name === option.value))}
                    searchable={true}
                    options={serviceProviderOptions}
                    className="service-providers"
                    placeholder={I18n.t("policies.serviceProvidersPlaceholderPolicy")}
                    onChange={val => internalUpdatePolicy({
                        serviceProviderIds: isEmpty(val) ? [] :
                            val.map(sp => ({name: sp.value}))
                    })}
                    isMulti={true}/>
            </div>
            {(!initial && isEmpty(policy.data.serviceProviderIds)) &&
                <ErrorIndicator adjustMargin={true}
                                msg={I18n.t("forms.required", {name: I18n.t("policies.serviceProviders")})}/>}
        </>
    );

    const renderAccessRuleSelect = () =>
        <SelectField value={policy.data.denyRule ? accessOptions[1] : accessOptions[0]}
                     required={true}
                     className="select-access-rule"
                     disabled={hasRoleValuesUnavailable}
                     onChange={option => denyRuleToggle(option.value)}
                     options={accessOptions}/>;

    const renderRegFilters = () => (
        <>
            <div className="filters">
                {policy.data.attributes.map((attribute, index) =>
                    <Fragment key={index}>
                        <div className="deletable-attribute">
                            {index === 0 && renderAccessRuleSelect()}
                            {index !== 0 &&
                                <SelectField
                                    value={policy.data.allAttributesMustMatch ? orOptions[0] : orOptions[1]}
                                    required={true}
                                    className="select-access-rule"
                                    onChange={() => internalUpdatePolicy({allAttributesMustMatch: !policy.data.allAttributesMustMatch})}
                                    options={orOptions}/>
                            }
                            <SelectField placeholder={I18n.t("appAccess.attributePlaceholder")}
                                         value={isEmpty(attribute.name) ? null : allowedAttributes.find(attr => attr.value === attribute.name)}
                                         required={true}
                                         className="attribute-name"
                                         disabled={roleValuesUnavailable(attribute)}
                                         onChange={option => attributeSelected(option, index)}
                                         options={policy.data.denyRule ? allowedAttributes
                                             .filter(option => option.allowedInDenyRule) : allowedAttributes}/>

                            <span className="conditional-options">{conditionalOptions[0].label}</span>

                            <SelectField value={attributeValueFor(attribute)}
                                         disabled={roleValuesUnavailable(attribute)}
                                         creatable={!enumOptionsFor(attribute.name)}
                                         isMulti={!!enumOptionsFor(attribute.name)}
                                         options={enumOptionsFor(attribute.name) || undefined}
                                         required={true}
                                         className="attribute-value"
                                         error={!initial && isEmpty(attribute.value) && !(isEmpty(attribute.name) && cidrNotations.length > 0)}
                                         placeholder={I18n.t(`appAccess.permittedValues${!enumOptionsFor(attribute.name) ? "" : "Enum"}Placeholder`)}
                                         onChange={values => attributeValueChanged(values, index)}
                            />
                            {!roleValuesUnavailable(attribute) && <>
                                <HelpIcon id="policy.attributes"/>
                                <Button variant="ghost" size="icon"
                                        onClick={() => attributeDeleted(index)}
                                >
                                    <TrashIcon/>
                                </Button>
                            </>}
                        </div>
                        {roleValuesUnavailable(attribute) &&
                            <ErrorIndicator adjustMargin={false}
                                            decode={false}
                                            msg={I18n.t("appAccess.roleValuesUnavailable", {reference: policy.id || policy.data.name})}/>}
                        {!isEmpty(attributeValueErrors[attribute.name]) &&
                            <ErrorIndicator adjustMargin={false}
                                            msg={I18n.t("appAccess.attributeValueErrors",
                                                {
                                                    name: allowedAttributes.find(attr => attr.value === attribute.name).label,
                                                    values: splitListSemantically(
                                                        attributeValueErrors[attribute.name].map(val => `'${val}'`),
                                                        I18n.t("forms.and"))
                                                })}/>}
                    </Fragment>)}
                {renderCidrEntries(index => index === 0 ?
                    // Without attributes the first IP range row holds the Permit / Deny choice
                    (isEmpty(policy.data.attributes) ? renderAccessRuleSelect() : <SelectField
                        value={policy.data.allAttributesMustMatch ? orOptions[0] : orOptions[1]}
                        required={true}
                        className="select-access-rule"
                        onChange={() => internalUpdatePolicy({allAttributesMustMatch: !policy.data.allAttributesMustMatch})}
                        options={orOptions}/>) :
                    <span className="cidr-separator">{I18n.t("forms.or").toLowerCase()}</span>,
                    <>
                        <span className="cidr-label">{I18n.t("appAccess.ipAddressLabel")}</span>
                        <span className="conditional-options">{conditionalOptions[0].label}</span>
                    </>)}
                {(!initial && !hasValidAttributes() && cidrNotations.length === 0) &&
                    <ErrorIndicator msg={I18n.t("policies.attributesOrIpRangeRequired")}/>}
                {renderAddButtons(() => attributeAdded({name: null}))}
            </div>

            <InputField name={I18n.t("appAccess.denyEn")}
                        value={policy.data.denyAdvice}
                        required={true}
                        error={!initial && isEmpty(policy.data.denyAdvice)}
                        placeholder={I18n.t("appAccess.denyPlaceholder")}
                        onChange={e => internalUpdatePolicy({denyAdvice: e.target.value})}
            />
            {(!initial && isEmpty(policy.data.denyAdvice)) &&
                <ErrorIndicator adjustMargin={true}
                                msg={I18n.t("forms.required", {name: I18n.t("appAccess.denyEn")})}/>}

            <InputField name={I18n.t("appAccess.denyNl")}
                        value={policy.data.denyAdviceNl}
                        required={true}
                        error={!initial && isEmpty(policy.data.denyAdviceNl)}
                        placeholder={I18n.t("appAccess.denyPlaceholder")}
                        onChange={e => internalUpdatePolicy({denyAdviceNl: e.target.value})}
            />
            {(!initial && isEmpty(policy.data.denyAdviceNl)) &&
                <ErrorIndicator adjustMargin={true}
                                msg={I18n.t("forms.required", {name: I18n.t("appAccess.denyNl")})}/>}
        </>
    );

    // leadingElement(index) is rendered first in each IP range row, conditionElement after it
    const renderCidrEntries = (leadingElement, conditionElement) =>
        cidrNotations.map((cidr, index) =>
            <div className="cidr-entry" key={`cidr-${index}`}>
                <div className="cidr-inputs">
                    {leadingElement(index)}
                    {conditionElement}
                    <div className="input-field-wrapper">
                        <InputField value={cidr.ipAddress}
                                    placeholder="192.168.1.0"
                                    customClassName="ip-address-input-field"
                                    onChange={e => cidrChanged(index, "ipAddress", e.target.value)}
                                    onBlur={() => cidrBlurred(index)}
                        />
                        {cidr.ipInfo &&
                            <div className="cidr-info">
                                <span>{I18n.t("appAccess.ipAddress", {type: cidr.ipInfo.ipv4 ? "IPv4" : "IPv6"})}</span>
                                <span>{I18n.t("appAccess.networkAddress")}: {cidr.ipInfo.networkAddress}</span>
                                <span>{I18n.t("appAccess.broadcastAddress")}: {cidr.ipInfo.broadcastAddress}</span>
                                <span>{I18n.t("appAccess.capacity")}: {cidr.ipInfo.capacity}</span>
                            </div>}
                    </div>
                    <span>{I18n.t("appAccess.prefix")}</span>
                    <InputField value={`${cidr.prefix}`}
                                placeholder="24"
                                customClassName="prefix-input-field"
                                onChange={e => cidrChanged(index, "prefix", e.target.value)}
                                onBlur={() => cidrBlurred(index)}
                    />
                    <Button variant="ghost" size="icon"
                            onClick={() => cidrDeleted(index)}
                    >
                        <TrashIcon/>
                    </Button>
                </div>
                {!isEmpty(cidrErrors[index]) &&
                    <ErrorIndicator msg={cidrErrors[index]}/>
                }
            </div>);

    const renderAddButtons = onAttributeAdded => (
        <div className="add-buttons-row">
            <Button variant="outline"
                    onClick={onAttributeAdded}>
                <span dangerouslySetInnerHTML={{__html: sanitize(`+ ${I18n.t("appAccess.addAttributePlaceholder")}`)}}/>
            </Button>
            <Button variant="outline"
                    onClick={cidrAdded}>
                <span dangerouslySetInnerHTML={{__html: sanitize(`+ ${I18n.t("appAccess.addIpRange")}`)}}/>
            </Button>
        </div>
    );

    const renderStepUpSettings = () => (
        <>
            <div className="step-up-settings">
                {/* LoA level selector row */}
                <div className="loa-selector-row">
                    <SelectField value={loaOptions.find(o => o.value === loa.level) || null}
                                 required={true}
                                 className="loa-level-select"
                                 placeholder={I18n.t("appAccess.requireLoa", {level: "..."})}
                                 error={!initial && isEmpty(loa.level)}
                                 onChange={option => internalUpdateLoa({level: option.value})}
                                 options={loaOptions}/>
                    <span className="when-label">{I18n.t("appAccess.when")}</span>
                </div>
                {(!initial && isEmpty(loa.level)) &&
                    <ErrorIndicator adjustMargin={true}
                                    msg={I18n.t("appAccess.loaRequired")}/>}

                {/* Step attribute rows */}
                {loa.attributes.map((attribute, index) =>
                    <Fragment key={index}>
                        <div className="deletable-attribute">
                            {index !== 0 &&
                                <SelectField
                                    value={loa.allAttributesMustMatch ? orOptions[0] : orOptions[1]}
                                    required={true}
                                    className="select-access-rule"
                                    onChange={() => internalUpdateLoa({allAttributesMustMatch: !loa.allAttributesMustMatch})}
                                    options={orOptions}/>
                            }
                            <SelectField placeholder={I18n.t("appAccess.attributePlaceholder")}
                                         value={isEmpty(attribute.name) ? null : allowedAttributes.find(attr => attr.value === attribute.name)}
                                         required={true}
                                         className="attribute-name"
                                         disabled={roleValuesUnavailable(attribute)}
                                         onChange={option => stepAttributeSelected(option, index)}
                                         options={allowedAttributes}/>

                            <SelectField
                                value={attribute.negated ? negatedConditionalOptions[1] : negatedConditionalOptions[0]}
                                required={true}
                                className="conditional-options"
                                disabled={roleValuesUnavailable(attribute)}
                                onChange={() => stepAttributeNegatedChanged(index)}
                                options={negatedConditionalOptions}/>

                            <SelectField value={attributeValueFor(attribute)}
                                         disabled={roleValuesUnavailable(attribute)}
                                         creatable={!enumOptionsFor(attribute.name)}
                                         isMulti={!!enumOptionsFor(attribute.name)}
                                         options={enumOptionsFor(attribute.name) || undefined}
                                         required={true}
                                         className="attribute-value"
                                         error={!initial && isEmpty(attribute.value)}
                                         placeholder={I18n.t(`appAccess.permittedValues${!enumOptionsFor(attribute.name) ? "" : "Enum"}Placeholder`)}
                                         onChange={values => stepAttributeValueChanged(values, index)}
                            />
                            {!roleValuesUnavailable(attribute) && <>
                                <HelpIcon id="policy.attributes"/>
                                <Button variant="ghost" size="icon"
                                        onClick={() => stepAttributeDeleted(index)}
                                >
                                    <TrashIcon/>
                                </Button>
                            </>}
                        </div>
                        {roleValuesUnavailable(attribute) &&
                            <ErrorIndicator adjustMargin={false}
                                            decode={false}
                                            msg={I18n.t("appAccess.roleValuesUnavailable", {reference: policy.id || policy.data.name})}/>}
                        {!isEmpty(attributeValueErrors[attribute.name]) &&
                            <ErrorIndicator adjustMargin={false}
                                            msg={I18n.t("appAccess.attributeValueErrors",
                                                {
                                                    name: allowedAttributes.find(attr => attr.value === attribute.name).label,
                                                    values: splitListSemantically(
                                                        attributeValueErrors[attribute.name].map(val => `'${val}'`),
                                                        I18n.t("forms.and"))
                                                })}/>}
                    </Fragment>)}
                {renderCidrEntries(() => <span>{I18n.t("appAccess.andIPAddress")}</span>,
                    <SelectField
                        value={loa.negateCidrNotation ? negatedConditionalOptions[1] : negatedConditionalOptions[0]}
                        required={true}
                        className="conditional-options"
                        onChange={() => internalUpdateLoa({negateCidrNotation: !loa.negateCidrNotation})}
                        options={negatedConditionalOptions}/>)}

                {renderAddButtons(stepAttributeAdded)}
            </div>
        </>
    );

    const renderActions = () => (
        <div className="actions">
            <div className="submit-actions">
                <Button variant="outline"
                        onClick={() => returnToApplication ?
                            navigate(`/application-detail/${returnToApplication.manageType}/${returnToApplication.manageId}/access`) :
                            refreshPolicies()}>
                    <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("forms.cancel"))}}/>
                </Button>
                <Button onClick={() => submit()}
                        disabled={hasRoleValuesUnavailable || (!initial && !isValid())}>
                    <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t(`appAccess.${isExistingPolicy ? "submitExisting" : "submitNew"}`))}}/>
                </Button>
            </div>
        </div>
    );

    const renderPolicyChip = policy => {
        const active = policy.data.active;
        const activeTranslation = active ? "active" : "paused";
        return (
            <Badge variant={active ? "success" : "secondary"}>
                {I18n.t(`appAccess.${activeTranslation}`)}
            </Badge>
        );
    }

    const {open, cancel, action, question, okButton} = confirmation;

    return (
        <div className="policy-form-container">
            {open && <ConfirmationDialog confirm={action}
                                         cancel={cancel}
                                         confirmationHeader={I18n.t("confirmationDialog.confirm")}
                                         confirmationTxt={okButton}
                                         question={question}
            />}
            <div className="policy-form-header">
                {returnToApplication &&
                    <a className="back-to-application"
                       onClick={() => navigate(`/application-detail/${returnToApplication.manageType}/${returnToApplication.manageId}`)}>
                        <ArrowLeftIcon/>
                        <span>{I18n.t("policies.backToApplication", {name: returnToApplication.appName})}</span>
                    </a>}
                <div className="header-top">
                    <h2 className="text-[length:var(--text-xl-font-size)] m-0">{I18n.t(`appAccess.${isExistingPolicy ? (isStep ? "editStepUpPolicy" : "editPolicy") : (isStep ? "newStepUpPolicy" : "newPolicy")}`)}</h2>
                    {isExistingPolicy &&
                        <div className="policy-header-actions">
                            {renderPolicyChip(policy)}
                            <Button variant="ghost" onClick={() => doDeletePolicy(true, policy)}>
                                <TrashIcon/><span>{I18n.t("forms.delete")}</span>
                            </Button>
                        </div>}
                </div>
            </div>

            <div className="policy-form">
                {renderPolicyTypeSection()}
                {renderNameSection()}
                {renderServiceProviders()}
                {isStep ? renderStepUpSettings() : renderRegFilters()}
            </div>
            {renderActions()}
        </div>
    );
}
