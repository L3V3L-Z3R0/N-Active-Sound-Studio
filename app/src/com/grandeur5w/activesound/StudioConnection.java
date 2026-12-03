package com.grandeur5w.activesound;
import org.json.JSONObject;
interface StudioConnection {JSONObject model();void dispatch(String action,JSONObject args);void visible(boolean shown);void close();}
