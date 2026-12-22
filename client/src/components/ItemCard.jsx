import "./ItemCard.scss";
import React from "react";
import {Card} from "@surfnet/curve-react";

//One card with a list of items, separated by a line. An item with the class name 'clickable' has a hover state
export const ItemCard = ({children}) => (
    <Card className="item-card">
        {children}
    </Card>
);
