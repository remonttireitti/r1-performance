package fi.remonttireitti.r1.measurement

/**
 * Log p - h -kaavion piirtokelpoisuus.
 *
 * Kaavio tarvitsee imu- ja korkeapaineen sekä imu- ja kuumakaasun
 * lämpötilan. Jos joku näistä puuttuu, kaaviota ei piirretä lainkaan:
 * osittainen piirros antaisi väärän kuvan kierroksesta, joten kaaviosivu
 * näytetään vasta, kun kaikki tarvittavat mittaukset ovat olemassa.
 */
object LogPhAvailability {

    /**
     * Onko kaavion piirtämiseen tarvittavat mittaukset käytettävissä.
     *
     * @param sensors viimeisin anturilukema
     * @return true, kun kaavio voidaan piirtää
     */
    fun canDraw(sensors: SensorSnapshot): Boolean =
        sensors.pLowBarG != null &&
            sensors.pHighBarG != null &&
            sensors.tSuctionC != null &&
            sensors.tDischargeC != null

    /**
     * Luettelo puuttuvista mittauksista.
     *
     * @param sensors viimeisin anturilukema
     * @return puuttuvien mittausten nimet
     */
    fun missing(sensors: SensorSnapshot): List<String> = buildList {
        if (sensors.pLowBarG == null) add("imupaine")
        if (sensors.pHighBarG == null) add("korkeapaine")
        if (sensors.tSuctionC == null) add("imukaasun lämpötila")
        if (sensors.tDischargeC == null) add("kuumakaasun lämpötila")
    }
}
