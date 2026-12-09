import React, {useEffect, useState} from 'react'
import {SidebarInset, SidebarProvider, Spinner} from "@surfnet/curve-react";
import './App.scss';
import {Navigate, Route, Routes, useLocation, useNavigate} from "react-router";
import {allowedAttributes, arp, configuration, csrf, logout, me, menu, privacy} from "./api/index.js";
import {useAppStore} from "./stores/AppStore.js";
import {Flash} from "./components/Flash.jsx";
import {Header} from "./components/Header.jsx";
import NotFound from "./pages/NotFound.jsx";
import RefreshRoute from "./pages/RefreshRoute.jsx";
import {Home} from "./pages/Home.jsx";
import {Footer} from "./components/Footer.jsx";
import {AccessFooter} from "./components/AccessFooter.jsx";
import Organization from "./pages/Organization.jsx";
import Institutions from "./pages/Institutions.jsx";
import About from "./pages/About.jsx";
import Applications from "./pages/Applications.jsx";
import {SharedMenu} from "./components/SharedMenu.jsx";
import {ApplicationForm} from "./pages/ApplicationForm.jsx";
import {Connection} from "./pages/Connection.jsx";
import {AuthorizedHeader} from "./components/AuthorizedHeader.jsx";
import {isEmpty} from "./utils/Utils.js";
import Landing from "./pages/Landing.jsx";
import JoinRequest from "./pages/JoinRequest.jsx";
import HomeSwitch from "./pages/HomeSwitch.jsx";
import {LoginRedirect} from "./pages/LoginRedirect.jsx";
import {markExplicitLogout, SESSION_STORAGE_LOCATION} from "./utils/Login.js";
import {Impersonating} from "./components/Impersonating.jsx";
import System from "./pages/System.jsx";
import {InvitationForm} from "./pages/InvitationForm.jsx";
import {Invitation} from "./pages/Invitation.jsx";
import {UserManagement} from "./organization/UserManagement.jsx";
import {UserDetail} from "./organization/UserDetail.jsx";
import {AuthenticationSwitch} from "./pages/AuthenticationSwitch.jsx";
import {flushSync} from "react-dom";
import ApplicationDetail from "./pages/ApplicationDetail.jsx";
import {activeMenuItem} from "./utils/MenuItems.js";
import Relax from "./pages/Relax.jsx";
import ExternalApplication from "./pages/ExternalApplication.jsx";
import Feedback from "./pages/Feedback.jsx";
import MyOrganization from "./pages/MyOrganization.jsx";
import ApplicationOverview from "./pages/ApplicationOverview.jsx";
import Profile from "./pages/Profile.jsx";
import Changelog from "./pages/Changelog.jsx";
import {UserFeedbackWidget} from "./components/UserFeedbackWidget.jsx";
import Policies from "./pages/Policies.jsx";
import ManageDetail from "./pages/ManageDetail.jsx";
import Statistics from "./pages/Statistics.jsx";
import AuditLog from "./pages/AuditLog.jsx";
import {currentOrganizationFromUser} from "./utils/Organization.js";
import PublicStats from "./pages/PublicStats.jsx";
import {Monitoring} from "./pages/Monitoring.jsx";
import I18n from "./locale/I18n.js";
import {parseUsedLanguages} from "./utils/Language.js";
import ConfirmationDialog from "./components/ConfirmationDialog.jsx";
import {useLogout} from "./hooks/UseLogout.jsx";

//Another application (e.g. Invite) sends the user here after logging out with ?logout=true. Access runs on another
//domain, so the user is logged out here as well and the next login is forced, to prevent signing in again through SSO
let endSession = null;
const endSessionWhenRequested = () => {
    //Cached, as the effect runs twice in development mode
    if (endSession) {
        return endSession;
    }
    const params = new URLSearchParams(window.location.search);
    if (params.get("logout") !== "true") {
        return Promise.resolve();
    }
    params.delete("logout");
    const search = params.toString();
    window.history.replaceState(window.history.state, "",
        window.location.pathname + (search ? `?${search}` : "") + window.location.hash);
    sessionStorage.removeItem(SESSION_STORAGE_LOCATION);
    markExplicitLogout();
    endSession = logout().catch(() => {});
    return endSession;
}

const App = () => {

    const [loading, setLoading] = useState(true);
    const [isAuthenticated, setIsAuthenticated] = useState(false);
    const [showErrorModal, setShowErrorModal] = useState(false);
    const [reference, setReference] = useState(null);
    const impersonator = useAppStore(state => state.impersonator);
    const feedbackWidgetEnabled = useAppStore(state => state.config.feedbackWidgetEnabled);
    const navigate = useNavigate();
    const currentLocation = useLocation();
    const logoutUser = useLogout();

    //The public pages scroll the window, so a page change must start at the top
    useEffect(() => {
        if (!isAuthenticated) {
            window.scrollTo(0, 0);
        }
    }, [currentLocation.pathname, isAuthenticated]);

    const loadUserOrganization = user => {
        //Another application (e.g. Invite) can switch the organization with an organizationId query parameter,
        //which is either the id or the manageIdentifier of one of the organizations of the user
        const requestedOrganizationId = new URLSearchParams(window.location.search).get("organizationId");
        if (!isEmpty(requestedOrganizationId)) {
            const requested = (user.organizationMemberships || [])
                .map(m => m.organization)
                .find(o => String(o.id) === requestedOrganizationId || o.manageIdentifier === requestedOrganizationId);
            const cleanedSearch = new URLSearchParams(window.location.search);
            cleanedSearch.delete("organizationId");
            const search = cleanedSearch.toString();
            window.history.replaceState(window.history.state, "",
                window.location.pathname + (search ? `?${search}` : "") + window.location.hash);
            if (requested) {
                localStorage.setItem("organization", requested.id.toString());
                useAppStore.setState(() => ({currentOrganization: requested}));
                return requested;
            }
        }
        const currentOrganization = useAppStore.getState().currentOrganization;
        if (currentOrganization?.id) {
            return currentOrganizationFromUser(user, currentOrganization.id);
        } else {
            const organizationId = localStorage.getItem("organization");
            if (isEmpty(organizationId)) {
                if (isEmpty(user.organizationMemberships)) {
                    return null;
                }
                const organization = user.organizationMemberships[0].organization;
                localStorage.setItem("organization", organization.id.toString());
                return organization;
            } else {
                return currentOrganizationFromUser(user, organizationId);
            }
        }
    }

    const refreshUser = callback => {
        me()
            .then(user => {
                const organization = loadUserOrganization(user);
                menu(organization?.id).then(menuResponse => {
                    useAppStore.setState(() => ({
                        user: user,
                        currentOrganization: organization,
                        menuItems: menuResponse.menuItems
                    }));
                    callback && callback();
                });
            })
    }

    useEffect(() => {
        endSessionWhenRequested().then(() => csrf()).then(token => {
            useAppStore.setState(() => ({csrfToken: token.token}));
            Promise.all([configuration(), arp(), privacy(), allowedAttributes()])
                .then(res => {
                    //The locale is determined before the config is known, make sure it is one of the used languages
                    const languages = parseUsedLanguages(res[0].usedLanguages);
                    if (!languages.includes(I18n.locale)) {
                        I18n.locale = languages.includes("en") ? "en" : languages[0];
                    }
                    useAppStore.setState(() => ({
                        config: res[0],
                        arp: res[1],
                        privacy: res[2],
                        allowedAttributes: res[3]
                    }));
                    setIsAuthenticated(res[0].authenticated);
                    if (res[0].authenticated) {
                        me()
                            .then(user => {
                                //If there are multiple organization memberships, we default to the one which was used to login
                                const organization = loadUserOrganization(user);
                                return menu(organization?.id).then(menuResponse => {
                                    useAppStore.setState(() => ({
                                        user: user,
                                        menuItems: menuResponse.menuItems,
                                        activeMenuItem: activeMenuItem(currentLocation),
                                        currentOrganization: organization
                                    }));
                                    const hasOrganizationMemberships = !isEmpty(user.organizationMemberships);
                                    let storedLocation = sessionStorage.getItem(SESSION_STORAGE_LOCATION);
                                    if (!isEmpty(storedLocation)) {
                                        // Do not remove the SESSION_STORAGE_LOCATION directly because in development mode this is called twice
                                        //Keep the query parameters of the landing page, e.g. the organizationGuid passed by Invite
                                        if (!storedLocation.startsWith("/accept") && !storedLocation.startsWith("/landing")
                                            && !hasOrganizationMemberships) {
                                            storedLocation = "/landing";
                                        }
                                        flushSync(() => {
                                            navigate(storedLocation, {replace: true});
                                            setTimeout(() => sessionStorage.removeItem(SESSION_STORAGE_LOCATION), 1000 * 5);
                                        });
                                        setTimeout(() => setLoading(false), 500);
                                    } else {
                                        setLoading(false);
                                    }
                                });
                            })
                            .catch(e => {
                                e.response.json().then(j => {
                                    const ref = j.reference || 999;
                                    setReference(ref);
                                    setLoading(false);
                                    setShowErrorModal(true);
                                })
                            })

                    } else {
                        setLoading(false);
                    }
                })
                .catch(() => {
                    setLoading(false);
                    navigate("/home");
                });
        })
    }, [impersonator]); // eslint-disable-line react-hooks/exhaustive-deps

    if (loading) {
        return <div className="loading-container"><Spinner className="size-8"/></div>
    }

    if (showErrorModal) {

        const proceed = () => {
            setLoading(true);
            setShowErrorModal(false);
            logoutUser(null, setIsAuthenticated);
            setTimeout(() => setLoading(false), 325);
        }

        return (
            <div className="access">
                <ConfirmationDialog confirm={proceed}
                                    confirmationHeader={I18n.t("forms.idpConfigException")}
                                    confirmationTxt={I18n.t("forms.proceed")}
                                    question={I18n.t("forms.idpConfigExceptionIfo", {reference: reference})}
                />
            </div>
        );
    }

    return (
        <div className="access">
            {isAuthenticated && <>
                <Flash/>
                {impersonator && <Impersonating/>}
                <SidebarProvider className="app-shell">
                    <SharedMenu currentLocation={currentLocation} setIsAuthenticated={setIsAuthenticated}/>
                    <SidebarInset>
                        <AuthorizedHeader setIsAuthenticated={setIsAuthenticated}/>
                        {feedbackWidgetEnabled && <UserFeedbackWidget/>}
                        <Routes>
                            <Route path="/" element={<Navigate replace to="/home"/>}/>
                            <Route path="/login" element={<Navigate replace to="/home"/>}/>
                            <Route path="/landing" element={<Landing refreshUser={refreshUser}/>}/>
                            <Route path="/home" element={<HomeSwitch/>}/>
                            <Route path="/relax" element={<Relax/>}/>
                            <Route path="/user/:organizationId/:membershipId" element={<UserDetail refreshUser={refreshUser}/>}/>
                            <Route path="/users/:organizationId/:tab?" element={<UserManagement refreshUser={refreshUser}/>}/>
                            <Route path="/organization/:organizationId/:tab?" element={<Organization/>}/>
                            <Route path="/application/:applicationId" element={<ApplicationForm/>}/>
                            <Route path="/join/:organisationId" element={<JoinRequest refreshUser={refreshUser}/>}/>
                            <Route path="/connection/:applicationId/:tab?/:connectionId?" element={<Connection/>}/>
                            <Route path="/invitation/:organizationId/:applicationId?" element={<InvitationForm/>}/>
                            <Route path="/accept" element={<Invitation refreshUser={refreshUser}/>}/>
                            <Route path="/profile" element={<Profile setIsAuthenticated={setIsAuthenticated}/>}/>
                            <Route path="/changelog" element={<Changelog/>}/>
                            <Route path="/external/:app?" element={<ExternalApplication/>}/>
                            <Route path="/application-detail/:manageType/:manageId/:tab?"
                                   element={<ApplicationDetail anonymous={false} refreshUser={refreshUser}/>}/>
                            <Route path="/manage/details/:manageType/:manageId"
                                   element={<ManageDetail/>}/>
                            <Route path="/refresh-route/:path" element={<RefreshRoute/>}/>
                            <Route path="/feedback" element={<Feedback/>}/>
                            <Route path="/idp/:organizationId/:tab?" element={<MyOrganization refreshUser={refreshUser}/>}/>
                            <Route path="/policies/:page?/:policyId?" element={<Policies/>}/>
                            <Route path="/authentication-switch" element={<AuthenticationSwitch/>}/>
                            <Route path="/accessible-apps" element={<ApplicationOverview accessible={true}/>}/>
                            <Route path="/catalogue" element={<ApplicationOverview accessible={false}/>}/>
                            <Route path="/statistics" element={<Statistics/>}/>
                            <Route path="/audit-log" element={<AuditLog/>}/>
                            <Route path="/system/:tab?" element={<System/>}/>
                            <Route path="*" element={<NotFound/>}/>
                        </Routes>
                        <AccessFooter/>
                    </SidebarInset>
                </SidebarProvider>
            </>}

            {!isAuthenticated &&
                <>
                    <Header currentLocation={currentLocation}/>
                    <Routes>
                        <Route path="/" element={<Navigate replace to="/home"/>}/>
                        {/*Invite sends users unknown in Access to /landing: login first, then start the landing flow*/}
                        <Route path="/landing" element={<LoginRedirect/>}/>
                        <Route path="/home" element={new URLSearchParams(currentLocation.search).get("login") === "true" ?
                            <LoginRedirect/> : <Home/>}/>
                        <Route path="/institutions" element={<Institutions/>}/>
                        <Route path="/about" element={<About/>}/>
                        <Route path="/applications" element={<Applications/>}/>
                        <Route path="/stats" element={<PublicStats/>}/>
                        <Route path="/status" element={<Monitoring/>}/>
                        <Route path="/application-detail/:manageType/:manageId/:tab?"
                               element={<ApplicationDetail anonymous={true}/>}/>
                        <Route path="/authentication-switch" element={<AuthenticationSwitch/>}/>
                        <Route path="/*" element={<LoginRedirect/>}/>
                    </Routes>
                    <Footer/>
                </>
            }
        </div>
    );
}

export default App;
