# Heating costs

Heating and hot water costs must be split mostly by consumption (Heating Costs Ordinance, _HeizkostenV_). The application calculates this itself from the readings of the heat cost allocators, heat meters and hot water meters – including tenant changes, estimated readings and the split of the CO₂ costs between tenant and landlord.

## Who may do it {#permissions}

Everybody who prepares utility statements sets up the heating and enters fuel stocks: **administrators**, **property managers**, **clerks** and **accountants**.

<!-- decision 71 -->

## Setting up the heating {#setup}

On the property page, section **Heating (HeizkostenV)**, click **Set up heating**:

![Heating setup](heating-costs-setup.png)

- **System:** heating and hot water (combined), heating only or hot water only.
- **Fuel:** gas, oil, pellets, electricity / heat pump or district heating.
- **Meters of the units:** heat cost allocators or heat meters.
- **Heating by consumption (%)** and **Hot water by consumption (%)**: 50–70 %, default 70 %; the rest is split by heated area.
- **Heat meter of the hot water** for combined systems; without it the formula of § 9 (2) is used.
- For oil and pellets the energy per litre or kg (default 10 and 4.8 kWh).
- **Valid from:** a changed setup applies to periods from this date.

Then give the heating cost types (BetrKV no. 4–6) the key **Heating cost regulation**. For units whose heated area differs from their area, enter the **Heated area** on the unit.

<!-- decisions 96, 97 -->

## Costs {#costs}

All bills of the heating cost types in the billing period count: fuel, operating electricity, maintenance and cleaning, chimney sweep, metering service and device rental.

- **Gas, electricity, district heating:** the bills of the period.
- **Oil and pellets:** only the fuel actually consumed. Record the **Fuel stock** at the start and end of each billing period; consumption = opening stock + purchases − closing stock, valued first-in-first-out from the purchase bills. A missing opening or closing stock is an error in [step 2](utility-statements.md#step-2) of the utility statement: it stops the statement until you enter the stock (**Open heating**) or accept it with a note – then the fuel bills of the period count as they are.

<!-- decision 98; requirement 213, decision 603 -->

## Readings {#readings}

The calculation needs the readings of all devices at the start and end of the period and at every tenant change. The move-out readings of the handover protocol are used automatically.

## The calculation {#calculation}

The calculation runs with the utility statement. Step 4 **Calculate and check** of the run shows its steps and warnings; every tenant's letter contains a section with total costs, split, own consumption and area.

**Reference example** – combined system, three apartments A 60 m², B 90 m², C 50 m² (200 m² heated area), consumption share 70 %, total costs €6,000.00. The heat meter of the hot water measured 6,000 of 30,000 kWh = 20 %: hot water €1,200.00, heating €4,800.00.

|                                                              |            A |            B |            C |        Total |
| ------------------------------------------------------------ | -----------: | -----------: | -----------: | -----------: |
| Heat cost allocator units                                    |        1,200 |        2,000 |          800 |        4,000 |
| Heating 70 % by consumption (3,360.00 ÷ 4,000 = 0.84 €/unit) |     1,008.00 |     1,680.00 |       672.00 |     3,360.00 |
| Heating 30 % by area (1,440.00 ÷ 200 = 7.20 €/m²)            |       432.00 |       648.00 |       360.00 |     1,440.00 |
| Hot water m³                                                 |           20 |           30 |           10 |           60 |
| Hot water 70 % by consumption (840.00 ÷ 60 = 14.00 €/m³)     |       280.00 |       420.00 |       140.00 |       840.00 |
| Hot water 30 % by area (360.00 ÷ 200 = 1.80 €/m²)            |       108.00 |       162.00 |        90.00 |       360.00 |
| **Total**                                                    | **1,828.00** | **2,910.00** | **1,262.00** | **6,000.00** |

<!-- requirement 028, phase-6 reference example -->

## Without a heat meter for hot water {#formula}

For combined systems the energy for hot water should be measured by a heat meter (§ 9 (2) HeizkostenV). Without one the application uses the formula 2.5 kWh/(m³·K) × hot water m³ × (60 °C − 10 °C), or 32 kWh per m² of heated area if the hot water volume is unknown, and shows a warning.

## Tenant change {#tenant-change}

When a tenant moves out during the period:

- consumption is split by the interim reading (the move-out reading);
- the area share of heating is split by **degree days** – a fixed table giving the cold months more weight (January 170 ‰, February 150 ‰, March 130 ‰, April 80 ‰, May 40 ‰, June to August 13⅓ ‰ each, September 30 ‰, October 80 ‰, November 120 ‰, December 160 ‰);
- the area share of hot water is split by days.

Example: tenant change in C on 30 June (interim reading C1 500 units and 6 m³, C2 300 units and 4 m³). January to June are 583⅓ ‰ of the degree days:

| C                   | Heating consumption | Heating area | Hot water consumption | Hot water area |      Total |
| ------------------- | ------------------: | -----------: | --------------------: | -------------: | ---------: |
| C1 (1 Jan – 30 Jun) |              420.00 |       210.00 |                 84.00 |          44.63 | **758.63** |
| C2 (1 Jul – 31 Dec) |              252.00 |       150.00 |                 56.00 |          45.37 | **503.37** |

Without interim reading the whole share of the unit is split this way, with a warning.

<!-- decision 99 -->

## Estimated readings {#estimates}

A failed device is estimated by hand with a reason (see [Meters](meters.md#estimated)). If estimated devices cover more than 25 % of the heated area, all costs of the system in that period are split by area only, and the check shows a warning (§ 9a HeizkostenV).

<!-- decision 100 -->

## CO₂ cost split {#co2}

For residential leases heated with gas, oil or pellets, the CO₂ costs stated on the fuel bills are split between tenant and landlord by the ten-step model of the CO₂ Cost Allocation Act (_CO2KostAufG_): the emissions per m² living area and year decide the tenant's share.

| kg CO₂/m²/year |  < 12 | 12–17 | 17–22 | 22–27 | 27–32 | 32–37 | 37–42 | 42–47 | 47–52 | ≥ 52 |
| -------------- | ----: | ----: | ----: | ----: | ----: | ----: | ----: | ----: | ----: | ---: |
| Tenant share   | 100 % |  90 % |  80 % |  70 % |  60 % |  50 % |  40 % |  30 % |  20 % |  5 % |

Commercial leases are split 50 : 50. The landlord's share is deducted in the tenant's statement and appears in the owner statement. Enter the CO₂ emissions and costs on the fuel bills; without them the split is not applied and the check warns.

<!-- decision 101 -->

## Not calculated {#not-included}

Monthly consumption information (§ 6a, needs remote-read devices), rating factors per radiator (enter rated units), the import of metering service files and the tenant's right to cut 15 % (§ 12) are not part of the calculation. A unit without a heating meter takes part by area only, and the check points out the tenant's right to cut.

<!-- decision 102 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

HeizkostenV §§ 7–9 (consumption share and hot water), § 9a (estimates), § 9b (tenant change), § 12 (cut by 15 %); CO2KostAufG §§ 5–8 (split of the CO₂ costs). Please check the steps once with your metering service. This help is not legal advice.

## Related chapters {#related}

- [Meters and readings](meters.md)
- [Utility statements](utility-statements.md)
- [Metering service amounts](external-cost-shares.md)
