"""Illustrative INR, annual full-year site equivalents. No sales data."""
import math
for price,monthly,sites in [(10,50,(1,2,3)),(20,100,(2,5,10)),(30,150,(3,9,18))]:
    print(price,monthly,"mature sites to cover fixed",math.ceil(120000/((price-4)*monthly*12)))
    previous=0
    for year,count in enumerate(sites,1):
        volume=count*12*monthly
        sales=volume*price
        cost=120000+volume*4+6000*(count-previous)
        print(year,count,volume,sales,cost,sales-cost)
        previous=count
