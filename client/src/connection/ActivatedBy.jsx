import "./ActivatedBy.scss";
import React, {useMemo, useState} from "react";
import I18n from "../locale/I18n";
import {Entities} from "../components/Entities.jsx";
import {AppLogo} from "../components/AppLogo.jsx";
import SelectField from "../components/SelectField.jsx";
import {isEmpty} from "../utils/Utils.js";
import {formatLongDate} from "../utils/Date.js";

const ALL = "all";

export const ActivatedBy = ({application, identityProviders}) => {

    const [connectionFilter, setConnectionFilter] = useState(ALL);

    const locale = I18n.locale;
    const filterOptions = useMemo(() => [
        {value: ALL, label: I18n.t("activatedBy.allConnections")},
        ...(application.connections || []).map(connection => ({value: connection.name, label: connection.name}))
    ], [application.connections]);

    const rows = useMemo(() => identityProviders
        .map(idp => ({
            ...idp,
            name: idp[`name:${locale}`] || idp["name:en"] || idp["name:nl"] || idp.entityid,
            connectionNames: (idp.connections || []).join(", ")
        }))
        .filter(idp => connectionFilter === ALL || (idp.connections || []).includes(connectionFilter))
        .sort((i1, i2) => i1.name.toLowerCase().localeCompare(i2.name.toLowerCase())), [identityProviders, connectionFilter, locale]);

    const columns = [
        {
            key: "idpLogo",
            header: "",
            nonSortable: true,
            hideHeader: true,
            mapper: idp => <AppLogo className="idp-logo" src={idp.logo}/>
        },
        {
            key: "name",
            header: I18n.t("activatedBy.institution"),
            //Align the header with the left edge of the table, above the logo
            headerColSpan: 2,
            mapper: idp => <span className="idp-name">{idp.name}</span>
        },
        {
            key: "connectionNames",
            header: I18n.t("activatedBy.connection"),
            mapper: idp => idp.connectionNames
        },
        {
            key: "publishedOn",
            header: I18n.t("activatedBy.publishedOn"),
            mapper: idp => formatLongDate(idp.publishedOn, true, false)
        }
    ];

    return (
        <div className="activated-by">
            <h2 className="text-[length:var(--text-xl-font-size)]">{I18n.t("activatedBy.title")}</h2>
            <p className="info">{I18n.t("activatedBy.description")}</p>
            {isEmpty(identityProviders) && <p className="zero-state">{I18n.t("activatedBy.zeroState")}</p>}
            {!isEmpty(identityProviders) &&
                <Entities entities={rows}
                          modelName="activatedBy"
                          defaultSort="name"
                          hideTitle={true}
                          columns={columns}
                          displaySearch={true}
                          searchAttributes={["name", "connectionNames"]}
                          searchPlaceholder={I18n.t("activatedBy.searchPlaceHolder")}
                          searchAlignLeft={true}
                          filters={<SelectField value={filterOptions.find(option => option.value === connectionFilter)}
                                           options={filterOptions}
                                           onChange={option => setConnectionFilter(option.value)}/>}
                />}
        </div>
    );
}
