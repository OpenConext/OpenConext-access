import React, {useEffect, useMemo, useRef, useState} from "react";
import {useAppStore} from "../stores/AppStore";
import {useNavigate, useParams} from "react-router";
import {
    contractByOrganization,
    createContractForOrganization,
    deleteOrganizationById,
    identityProvidersByUsedConnectionsForOrganization,
    organizationMineById,
    updateOrganizationMetaData,
    updateOrganizationName
} from "../api/index.js";
import {isEmpty, stopEvent, sanitize} from "../utils/Utils.js";
import "./MyOrganization.scss";
import I18n, {tArray} from "../locale/I18n";
import DOMPurify from "dompurify";
import {ORGANIZATION_STATUSES} from "../utils/Manage.js";
import {authorities, isOrganizationAdmin} from "../utils/Permissions.js";
import {
    Alert,
    AlertDescription,
    AlertDialog,
    AlertDialogAction,
    AlertDialogCancel,
    AlertDialogContent,
    AlertDialogDescription,
    AlertDialogFooter,
    AlertDialogHeader,
    AlertDialogMedia,
    AlertDialogTitle,
    AlertTitle,
    Badge,
    Button,
    Field,
    FieldDescription,
    FieldLabel,
    Input,
    Spinner
} from "@surfnet/curve-react";
import {BuildingOfficeIcon, EnvelopeSimpleIcon, HourglassIcon, InfoIcon, TrashIcon} from "@phosphor-icons/react";
import {ContactPersons} from "../components/ContactPersons.jsx";
import {contactSectionValid, convertServerApplicationToClient} from "../utils/Application.js";
import {mainMenuItems} from "../utils/MenuItems.js";
import InputField from "../components/InputField.jsx";
import SelectField from "../components/SelectField.jsx";
import {ConnectionInUseWarning, units} from "../connection/ConnectionInUseWarning.jsx";
import {currentOrganizationFromUser} from "../utils/Organization.js";
import {countryOptions} from "../utils/countries.js";
import ConfirmationDialog from "../components/ConfirmationDialog.jsx";
import ErrorIndicator from "../components/ErrorIndicator.jsx";
import {useShallow} from "zustand/react/shallow";
import {TabHeader} from "../components/TabHeader.jsx";

const sections = {
    contactPersons: "contactPersons",
    general: "general",
    agreement: "agreement"
}

const CONTRACT_REQUIRED_FIELDS = ["organizationName", "signeeName", "email", "telephone"];

const MyOrganization = ({refreshUser}) => {

    const {user, setFlash, config, currentOrganization} = useAppStore(useShallow(state => ({
        user: state.user,
        setFlash: state.setFlash,
        config: state.config,
        currentOrganization: state.currentOrganization
    })));

    const {organizationId} = useParams();
    const {tab} = useParams();

    const [loading, setLoading] = useState(true);
    const [organization, setOrganization] = useState({});
    const [externalOrganization, setExternalOrganization] = useState(true);
    const [confirmation, setConfirmation] = useState({});
    const [focusedId, setFocusedId] = useState(null);
    const [initial, setInitial] = useState(true);
    const [affectedIdentityProviders, setAffectedIdentityProviders] = useState([]);

    const [contract, setContract] = useState(null);
    const [isNewContract, setIsNewContract] = useState(true);
    const [contractLoading, setContractLoading] = useState(true);
    const [contractInitial, setContractInitial] = useState(true);
    const [submitConfirmation, setSubmitConfirmation] = useState(false);
    const [jiraModal, setJiraModal] = useState({open: false, ticketKey: null});

    const inputRef = useRef(null);

    const navigate = useNavigate();

    const adminUser = useMemo(() => {
        const organizationIntegerIdentifier = parseInt(organizationId, 10);
        return user.superUser || (user.organizationMemberships || [])
            .some(om => om.authority === authorities.ADMIN && om.organization.id === organizationIntegerIdentifier);
    }, [user, organizationId]);

    useEffect(() => {
        if (isEmpty(organizationId)) {
            navigate("/home");
        } else {
            organizationMineById(organizationId)
                .then(res => {
                    const convertedOrganization = convertServerApplicationToClient(res);
                    setOrganization(convertedOrganization);
                    const isExternal = isEmpty(res.manageIdentifier);
                    setExternalOrganization(isExternal);
                    const currentSection = isExternal ? (tab === sections.agreement ? sections.agreement : sections.general) :
                        (isEmpty(tab) ? sections.contactPersons : tab);
                    navigate(`/idp/${organizationId}/${currentSection}`);
                    setLoading(false);
                    const organization = currentOrganizationFromUser(user, organizationId)
                    useAppStore.setState({
                        currentOrganization: organization,
                        breadcrumbPaths: [
                            {path: "/home", value: I18n.t("breadCrumb.access"), menuItemName: mainMenuItems.home},
                            {value: I18n.t("navigation.idp")}
                        ],
                        activeMenuItem: mainMenuItems.idp
                    });
                }).catch(() => {
                navigate("/home")
            });
        }
    }, [navigate, organizationId, user]); // eslint-disable-line react-hooks/exhaustive-deps

    useEffect(() => {
        if (inputRef.current) {
            inputRef.current.focus();
        }
    }, [focusedId]);

    const defaultContract = () => ({
        signeeName: user.name || "",
        signeeTitle: "",
        email: user.email || "",
        telephone: "",
        address: "",
        country: "",
        organizationName: organization.name || "",
    });

    const loadContract = () => {
        return contractByOrganization(organization.id)
            .then(res => {
                setContract(res);
                setIsNewContract(false);
                setContractLoading(false);
            })
            .catch(() => {
                setContract(defaultContract());
                setIsNewContract(true);
                setContractLoading(false);
            });
    };

    useEffect(() => {
        if (!externalOrganization || isEmpty(organization.id)) {
            return;
        }
        loadContract();
    }, [externalOrganization, organization.id]); // eslint-disable-line react-hooks/exhaustive-deps

    const canDeleteOrganization = externalOrganization && (user.superUser || isOrganizationAdmin(user, organization));

    if (loading) {
        return <div className="loading-container"><Spinner className="size-8"/></div>
    }

    const doDelete = (e, confirmationRequired) => {
        stopEvent(e);
        if (confirmationRequired) {
            setLoading(true);
            //First, fetch all the possible identityProvers affected by the deletion of this organization
            identityProvidersByUsedConnectionsForOrganization(organization.id)
                .then(res => {
                    setLoading(false);
                    setAffectedIdentityProviders(res);
                    setConfirmation({
                        open: true,
                        action: () => doDelete(null, false),
                        okButton: I18n.t(isEmpty(res) ? "myOrganization.deleteButton" : "forms.deleteAnyway")
                    });
                })
        } else {
            setLoading(true);
            setAffectedIdentityProviders([]);
            deleteOrganizationById(organization.id).then(() => {
                setConfirmation({});
                useAppStore.setState({
                    currentOrganization: {name: ""}
                });
                refreshUser();
                setTimeout(() => navigate("/home"), 350);
            })
        }
    }

    const renderContactPersonsSection = () => {
        return <ContactPersons application={organization}
                               setApplication={setOrganization}
                               setFocusedId={setFocusedId}
                               focusedId={focusedId}
                               inputRef={inputRef}
                               initial={initial}
                               readOnly={!adminUser}/>
    }

    const changeKeyWords = options => {
        const newMetaData = {...organization.metaData, keyWords: (options || []).map(option => option.value)}
        setOrganization({...organization, metaData: newMetaData});
    }

    const mfaAcrOptions = tArray("myOrganization.mfa.options", option => option);

    const changeBaseLevelMfa = option => {
        const newBaseLevel = option ? option.value : null;
        const additionalValues = (organization.metaData.supported_authncontext || []).slice(1);
        const combined = newBaseLevel
            ? [newBaseLevel, ...additionalValues.filter(value => value !== newBaseLevel)]
            : additionalValues;
        setOrganization({...organization, metaData: {...organization.metaData, supported_authncontext: combined}});
    }

    const changeAdditionalAcrValues = options => {
        const baseLevel = (organization.metaData.supported_authncontext || [])[0];
        const additionalValues = (options || []).map(option => option.value);
        const combined = baseLevel
            ? [baseLevel, ...additionalValues.filter(value => value !== baseLevel)]
            : additionalValues;
        setOrganization({...organization, metaData: {...organization.metaData, supported_authncontext: combined}});
    }

    const renderInternalGeneralSection = () => {
        const supportedAuthnContext = organization.metaData.supported_authncontext || [];
        const baseLevelValue = supportedAuthnContext[0] || null;
        const additionalValues = supportedAuthnContext.slice(1);
        const baseLevelOption = mfaAcrOptions.find(option => option.value === baseLevelValue) || null;
        const additionalOptions = mfaAcrOptions.filter(option => additionalValues.includes(option.value));
        return (
            <>
            <section className="inner-right">
                <h3 className="text-[length:var(--text-xl-font-size)] mb-[25px]">{I18n.t("myOrganization.generalSectionTitle")}</h3>
                <InputField name={I18n.t("myOrganization.name")}
                            value={organization.name}
                            disabled={true}/>

                <InputField name={I18n.t("myOrganization.entityID")}
                            value={organization.metaData.entityID}
                            disabled={true}/>

                <SelectField name={I18n.t("myOrganization.keyWords")}
                             value={(organization.metaData.keyWords || []).map(word => ({
                                 label: word,
                                 value: word
                             }))}
                             onChange={changeKeyWords}
                             isMulti={true}
                             disabled={!adminUser}
                             creatable={true}
                             info={I18n.t("myOrganization.keyWordsInfo")}
                             infoUnderLabel={true}
                />
            </section>
            {renderContactPersonsSection()}
            <section className="inner-right">
                <h3 className="text-[length:var(--text-xl-font-size)] mb-[25px]">{I18n.t("myOrganization.systemSectionTitle")}</h3>
                <SelectField name={I18n.t("myOrganization.mfa.baseLevelLabel")}
                             value={baseLevelOption}
                             options={mfaAcrOptions}
                             onChange={changeBaseLevelMfa}
                             disabled={!adminUser}
                             clearable={true}
                             info={I18n.t("myOrganization.mfa.baseLevelInfo")}
                             infoUnderLabel={true}
                />

                <SelectField name={I18n.t("myOrganization.mfa.additionalAcrLabel")}
                             className="additional-acr"
                             value={additionalOptions}
                             options={mfaAcrOptions.filter(option => option.value !== baseLevelValue)}
                             onChange={changeAdditionalAcrValues}
                             isMulti={true}
                             disabled={!adminUser}
                             info={I18n.t("myOrganization.mfa.additionalAcrInfo")}
                             infoUnderLabel={true}
                />
            </section>
            </>
        )
    }

    const saveInternalOrganization = () => {
        setInitial(false);
        if (contactSectionValid(organization)) {
            setLoading(true);
            updateOrganizationMetaData(organization.id, {
                contactPersons: organization.contactPersons,
                keyWords: organization.metaData.keyWords,
                supported_authncontext: organization.metaData.supported_authncontext || []
            })
                .then(() => {
                    refreshUser(() => setLoading(false));
                    setFlash(I18n.t("myOrganization.flash", {name: organization.name}));
                });
        }
    }

    const updateContractField = (field, value) => {
        setContract(prev => ({...prev, [field]: value}));
    }

    const isContractFormValid = () => contract && CONTRACT_REQUIRED_FIELDS.every(field => !isEmpty(contract[field]));

    const saveOrganizationNameOnly = () => {
        setLoading(true);
        updateOrganizationName(organization.id, organization.name)
            .then(() => {
                refreshUser(() => setLoading(false));
                setFlash(I18n.t("myOrganization.flash", {name: organization.name}));
            });
    }

    const doSaveExternalOrganization = () => {
        setInitial(false);
        if (isEmpty(organization.name)) {
            return;
        }
        saveOrganizationNameOnly();
    }

    const doRequestAgreement = () => {
        setContractInitial(false);
        if (!isContractFormValid()) {
            return;
        }
        if (config.testEnvironment) {
            confirmRequestAgreement();
        } else {
            setSubmitConfirmation(true);
        }
    }

    const confirmRequestAgreement = () => {
        setSubmitConfirmation(false);
        setLoading(true);
        const body = {...contract, providerName: organization.name};
        delete body.signedContract;
        createContractForOrganization(organization.id, body)
            .then(contractRes => {
                //Update the user right away, otherwise the 'contract required' banner persists elsewhere
                loadContract();
                if (contractRes.ticketKey) {
                    refreshUser(() => {
                        setLoading(false);
                        setJiraModal({open: true, ticketKey: contractRes.ticketKey});
                    });
                } else {
                    refreshUser(() => setLoading(false));
                    setFlash(I18n.t("contracts.flash.saved", {name: organization.name}));
                }
            })
            .catch(() => {
                setLoading(false);
                setFlash(I18n.t("forms.error"), "error");
            });
    }

    const doCancelGeneral = () => {
        setInitial(true);
        organizationMineById(organizationId).then(res => {
            setOrganization(convertServerApplicationToClient(res));
        });
    }

    const doCancelAgreement = () => {
        setContractInitial(true);
        setContractLoading(true);
        loadContract();
    }

    const renderDescribedField = (id, label, description, value, disabled, onChange, error) => (
        <div>
            <Field className="input-field">
                <FieldLabel htmlFor={id}>{label}</FieldLabel>
                <FieldDescription>{description}</FieldDescription>
                <Input id={id} className="bg-white" value={value || ""} disabled={disabled} onChange={onChange}/>
            </Field>
            {error && <ErrorIndicator msg={error}/>}
        </div>
    );

    const renderGeneralTab = () => (
        <>
            <section>
                <h3 className="text-[length:var(--text-xl-font-size)]">{I18n.t("myOrganization.generalSectionTitle")}</h3>
                {(organization.status === ORGANIZATION_STATUSES.PENDING_APPROVAL && !isEmpty(organization.ticketKey)) &&
                    <Alert variant="info">
                        <HourglassIcon/>
                        <AlertTitle>{I18n.t("myOrganization.pendingApprovalTitle")}</AlertTitle>
                        <AlertDescription dangerouslySetInnerHTML={{
                            __html: sanitize(I18n.t("myOrganization.pendingApprovalDescription",
                                {jiraKey: organization.ticketKey}))
                        }}/>
                    </Alert>}
                {renderDescribedField(
                    "organization-name",
                    I18n.t("myOrganization.nameLabel"),
                    I18n.t("myOrganization.nameDescription"),
                    organization.name,
                    !adminUser,
                    e => setOrganization({...organization, name: e.target.value}),
                    (!initial && isEmpty(organization.name)) ? I18n.t("forms.required", {name: I18n.t("myOrganization.nameLabel")}) : null
                )}
            </section>
            {adminUser &&
                <div className="form-actions">
                    <Button variant="outline" onClick={doCancelGeneral}>
                        <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("forms.cancel"))}}/>
                    </Button>
                    <Button onClick={doSaveExternalOrganization}>
                        <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("myOrganization.proceedButton"))}}/>
                    </Button>
                </div>}
        </>
    );

    const renderAgreementTab = () => {
        if (contractLoading || contract === null) {
            return <div className="loading-container"><Spinner className="size-8"/></div>;
        }
        const signed = !!contract.signedContract;
        const readOnly = signed || !isNewContract;
        return (
            <>
                <section>
                    <div className="section-header">
                        <h3 className="text-[length:var(--text-xl-font-size)]">{I18n.t("myOrganization.contractSectionTitle")}</h3>
                        {isNewContract &&
                            <Badge variant="warning">{I18n.t("myOrganization.noAgreement")}</Badge>}
                    </div>

                    {signed &&
                        <Alert variant={"info"}>
                            <InfoIcon/>
                            <AlertDescription
                                dangerouslySetInnerHTML={{__html: sanitize(I18n.t("contracts.signedReadonly"))}}/>
                        </Alert>}
                    {(!signed && !isNewContract) &&
                        <Alert variant={"info"}>
                            <HourglassIcon/>
                            <AlertTitle>{I18n.t("contracts.requestedTitle")}</AlertTitle>
                            <AlertDescription
                                dangerouslySetInnerHTML={{__html: sanitize(I18n.t(isEmpty(contract.ticketKey) ? "contracts.awaiting" : "contracts.awaitingWithTicket", {jiraKey: contract.ticketKey}))}}/>
                        </Alert>}

                    {renderDescribedField(
                        "contract-organization-name",
                        I18n.t("contracts.organizationName"),
                        I18n.t("contracts.organizationNameDescription"),
                        contract.organizationName,
                        readOnly,
                        e => updateContractField("organizationName", e.target.value),
                        (!contractInitial && isEmpty(contract.organizationName)) ? I18n.t("forms.required", {name: I18n.t("contracts.organizationName")}) : null
                    )}

                    <div className="field-row">
                        <InputField name={I18n.t("contracts.signeeTitle")}
                                    value={contract.signeeTitle}
                                    disabled={readOnly}
                                    optional={true}
                                    onChange={e => updateContractField("signeeTitle", e.target.value)}/>
                        <InputField name={I18n.t("contracts.signeeName")}
                                    value={contract.signeeName}
                                    disabled={readOnly}
                                    onChange={e => updateContractField("signeeName", e.target.value)}/>
                    </div>
                    {(!contractInitial && isEmpty(contract.signeeName)) &&
                        <ErrorIndicator msg={I18n.t("forms.required", {name: I18n.t("contracts.signeeName")})}/>}

                    <InputField name={I18n.t("contracts.email")}
                                value={contract.email}
                                disabled={readOnly}
                                onChange={e => updateContractField("email", e.target.value)}/>
                    {(!contractInitial && isEmpty(contract.email)) &&
                        <ErrorIndicator msg={I18n.t("forms.required", {name: I18n.t("contracts.email")})}/>}

                    <InputField name={I18n.t("contracts.telephone")}
                                value={contract.telephone}
                                disabled={readOnly}
                                onChange={e => updateContractField("telephone", e.target.value)}/>
                    {(!contractInitial && isEmpty(contract.telephone)) &&
                        <ErrorIndicator msg={I18n.t("forms.required", {name: I18n.t("contracts.telephone")})}/>}

                    <InputField name={I18n.t("contracts.address")}
                                value={contract.address}
                                disabled={readOnly}
                                optional={true}
                                onChange={e => updateContractField("address", e.target.value)}/>

                    <SelectField name={I18n.t("contracts.country")}
                                 options={countryOptions(I18n.locale)}
                                 value={countryOptions(I18n.locale).find(o => o.value === contract.country) || null}
                                 disabled={readOnly}
                                 optional={true}
                                 onChange={option => updateContractField("country", option ? option.value : "")}
                                 searchable={true}
                                 clearable={true}/>
                </section>

                {isNewContract &&
                    <div className="form-actions">
                        <Button variant="outline" onClick={doCancelAgreement}>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("forms.cancel"))}}/>
                        </Button>
                        <Button onClick={doRequestAgreement}>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("myOrganization.requestAgreementButton"))}}/>
                        </Button>
                    </div>}
            </>
        );
    }

    const externalActiveTab = () =>
        isOrganizationAdmin(user, currentOrganization) && tab === sections.agreement ? sections.agreement : sections.general;

    const renderExternalOrganizationSettings = () => (
        <div className="external-organization-settings">
            {externalActiveTab() === sections.agreement ? renderAgreementTab() : renderGeneralTab()}
        </div>
    );

    const pageHeader = (
        <div className="my-organization-header-container">
            <div className="top-header">
                <h1 className="text-[length:var(--text-2xl-font-size)]">{I18n.t("myOrganization.title")}</h1>
                {canDeleteOrganization &&
                    <Button variant="outline" onClick={e => doDelete(e, true)}>
                        <TrashIcon/>
                        <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("forms.delete"))}}/>
                    </Button>}
            </div>
            <p dangerouslySetInnerHTML={{
                __html: DOMPurify.sanitize(I18n.t("myOrganization.info"),
                    {ADD_ATTR: ['target'], ADD_TAGS: ['rel']})
            }}/>
        </div>
    );

    const {open, action, okButton} = confirmation;
    return (
        <div
            className="my-organization-outer-container">
            <AlertDialog open={!!open} onOpenChange={isOpen => !isOpen && setConfirmation({open: false})}>
                <AlertDialogContent>
                    <AlertDialogHeader>
                        <AlertDialogMedia className="bg-danger-subtle text-danger-subtle-foreground">
                            <BuildingOfficeIcon/>
                        </AlertDialogMedia>
                        <AlertDialogTitle>{I18n.t("myOrganization.deleteConfirmationTitle")}</AlertDialogTitle>
                        <AlertDialogDescription>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("myOrganization.deleteWarning"))}}/>
                            {!isEmpty(affectedIdentityProviders) &&
                                <ConnectionInUseWarning identityProviders={affectedIdentityProviders}
                                                        unit={units.organization}
                                                        applicationName="N/A"/>}
                        </AlertDialogDescription>
                    </AlertDialogHeader>
                    <AlertDialogFooter>
                        <AlertDialogCancel>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("forms.cancel"))}}/>
                        </AlertDialogCancel>
                        <AlertDialogAction variant="destructive" onClick={action}>
                            <span dangerouslySetInnerHTML={{__html: sanitize(okButton)}}/>
                        </AlertDialogAction>
                    </AlertDialogFooter>
                </AlertDialogContent>
            </AlertDialog>
            <AlertDialog open={submitConfirmation} onOpenChange={isOpen => !isOpen && setSubmitConfirmation(false)}>
                <AlertDialogContent>
                    <AlertDialogHeader>
                        <AlertDialogMedia>
                            <EnvelopeSimpleIcon/>
                        </AlertDialogMedia>
                        <AlertDialogTitle>{I18n.t("contracts.submitConfirmation.title")}</AlertDialogTitle>
                        <AlertDialogDescription>
                            {I18n.t("contracts.submitConfirmation.message")}
                        </AlertDialogDescription>
                    </AlertDialogHeader>
                    <AlertDialogFooter>
                        <AlertDialogCancel>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("forms.back"))}}/>
                        </AlertDialogCancel>
                        <AlertDialogAction onClick={confirmRequestAgreement}>
                            <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("contracts.submitConfirmation.confirm"))}}/>
                        </AlertDialogAction>
                    </AlertDialogFooter>
                </AlertDialogContent>
            </AlertDialog>
            {jiraModal.open &&
                <ConfirmationDialog
                    confirm={() => {
                        setJiraModal({open: false, ticketKey: null});
                        setFlash(I18n.t("contracts.flash.saved", {name: organization.name}));
                    }}
                    confirmationHeader={I18n.t("contracts.jiraModal.title")}
                    confirmationTxt={I18n.t("confirmationDialog.ok")}
                    question={I18n.t(`contracts.jiraModal.message${config.testEnvironment ? "Test" : ""}`, {jiraKey: jiraModal.ticketKey})}
                />}
            {externalOrganization ?
                <TabHeader tab={externalActiveTab()}
                           setTab={name => navigate(`/idp/${organizationId}/${name}`)}
                           hrefFor={name => `/idp/${organizationId}/${name}`}
                           tabNames={isOrganizationAdmin(user, currentOrganization) ? [sections.general, sections.agreement] : [sections.general]}>
                    {pageHeader}
                </TabHeader> : pageHeader}
            <div className="my-organization">
                {externalOrganization ? renderExternalOrganizationSettings() : (
                    <>
                        <div className="single-page-container">
                            {renderInternalGeneralSection()}
                        </div>
                        {adminUser &&
                            <div className="actions proceed">
                                <Button onClick={saveInternalOrganization}
                                        disabled={!initial && !contactSectionValid(organization) && isEmpty(organization.name)}
                                >
                                    <span dangerouslySetInnerHTML={{__html: sanitize(I18n.t("myOrganization.proceedButton"))}}/>
                                </Button>
                            </div>}
                    </>
                )}
            </div>
        </div>

    )

};
export default MyOrganization;
