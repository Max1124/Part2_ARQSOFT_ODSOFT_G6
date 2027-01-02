# To-be evidence, before the improvements

This is the first measurement of the microservices. It showed that they could not sustain 60 requests per second. The causes and the changes are in [Performance](../../microservices/ADD/Performance.md).

Microservices built from commit d25f361. Uncommitted code changes: 0. Started 2027-01-01T23:24 UTC.

Both systems ran on this computer, one at a time, with the same data and 2 CPUs in total. The microservices include the gateway and RabbitMQ in those 2 CPUs. Each test started from the original data, after a warm-up of 300 seconds. Each step has 180 seconds. The monolith is the image measured in [as-is-summary.md](as-is-summary.md).

## Resources at rest

Measured on the same day, in a test that started at 22:21 UTC.

| System | CPU used (of 2) | Memory |
|---|---|---|
| monolith | 0.02 | 310 MiB |
| microservices | 0.38 | 4303 MiB |

## Runs

| System | Run | Report | Average CPU used (of 2) | Memory at the end |
|---|---|---|---|---|
| monolith | 1 | [all-202701012249.md](all-202701012249.md) | not recorded | not recorded |
| microservices | 1 | [all-202701012345.md](all-202701012345.md) | 2.2 | 6642 MiB |

## Each rate

Median of the runs. A run is good when at most 5% of the requests take over 2 seconds, fail or are not sent.

| Requests per second | System | Answered per second | 95th percentile (ms) | Bad requests | Good runs |
|---|---|---|---|---|---|
| 60 | monolith | 61.5 | 64 | 0% | 1 of 1 |
| 60 | microservices | 37.5 | 31633 | 66.6% | 0 of 1 |
| 140 | monolith | 141.7 | 65 | 0% | 1 of 1 |
| 140 | microservices | 42 | 30240 | 83.5% | 0 of 1 |
| 150 | monolith | 150.8 | 67 | 0.1% | 1 of 1 |
| 150 | microservices | 42.5 | 29072 | 85.8% | 0 of 1 |
| 188 | monolith | 177.6 | 2798 | 19.3% | 0 of 1 |
| 188 | microservices | 44.6 | 28535 | 87.7% | 0 of 1 |

## Each operation at 60 requests per second

Milliseconds, median of the runs.

| Operation | Monolith, median | Microservices, median | Monolith, 95th percentile | Microservices, 95th percentile |
|---|---|---|---|---|
| authors.books | 3 | 821 | 4 | 8033 |
| authors.coauthors | 3 | 830 | 4 | 7685 |
| authors.create | 3 | 604 | 4 | 852 |
| authors.get | 2 | 701 | 3 | 8882 |
| authors.photo | 3 | 364 | 3 | 7321 |
| authors.search | 3 | 695 | 4 | 10346 |
| authors.top5 | 76 | 8109 | 94 | 20726 |
| authors.update | 3 | 640 | 3 | 6298 |
| books.avgDuration | 3 | 9051 | 4 | 29972 |
| books.create | 4 | 1830 | 5 | 6068 |
| books.get | 3 | 9966 | 3 | 32102 |
| books.lookupIsbn | 15 | 1349 | 26 | 6179 |
| books.photo | 3 | 359 | 3 | 2872 |
| books.registerIsbn | 9 | 1963 | 10 | 5224 |
| books.search | 4 | 683 | 5 | 2590 |
| books.searchAuthor | 3 | 11842 | 4 | 30042 |
| books.searchGenre | 11 | 15682 | 21 | 33591 |
| books.searchTitle | 4 | 12161 | 5 | 31358 |
| books.suggestions | 8 | 12130 | 12 | 29795 |
| books.top5 | 77 | 24970 | 92 | 42727 |
| books.update | 3 | 994 | 4 | 6336 |
| genres.avgDurationPerMonth | 47 | 4080 | 61 | 14153 |
| genres.avgLendings | 11 | 1311 | 12 | 3477 |
| genres.create | 3 | 822 | 4 | 4920 |
| genres.lendingsPerMonth | 46 | 4728 | 60 | 11555 |
| genres.list | 2 | 421 | 3 | 2091 |
| genres.rename | 3 | 964 | 3 | 994 |
| genres.top5 | 4 | 600 | 5 | 3184 |
| lending.avgDuration | 8 | 1085 | 11 | 12578 |
| lending.create | 10 | 28782 | 16 | 45127 |
| lending.get | 3 | 687 | 4 | 5047 |
| lending.overdue | 8 | 1531 | 12 | 7559 |
| lending.renew | 5 | 30016 | 6 | 49447 |
| lending.return | 4 | 29773 | 4 | 43441 |
| lending.search | 4 | 27984 | 5 | 42074 |
| readers.byName | 5 | 1228 | 8 | 2907 |
| readers.byPhone | 3 | 599 | 4 | 1731 |
| readers.channels | 4 | 970 | 4 | 5472 |
| readers.get | 7 | 929 | 8 | 4805 |
| readers.lendings | 4 | 661 | 5 | 3949 |
| readers.me | 3 | 566 | 3 | 2340 |
| readers.photo | 3 | 528 | 4 | 6242 |
| readers.register | 65 | 3799 | 76 | 10544 |
| readers.search | 8 | 884 | 17 | 7903 |
| readers.top5 | 28 | 2294 | 38 | 6129 |
| readers.top5ByGenre | 11 | 2059 | 14 | 6536 |
| readers.update | 3 | 2096 | 4 | 8488 |
| users.create | 60 | 2558 | 66 | 7721 |
| users.get | 3 | 635 | 3 | 2899 |
| users.login | 65 | 2419 | 72 | 5696 |
| users.search | 3 | 305 | 3 | 953 |
| users.update | 4 | 1596 | 4 | 1596 |

## Each operation at 140 requests per second

Milliseconds, median of the runs.

| Operation | Monolith, median | Microservices, median | Monolith, 95th percentile | Microservices, 95th percentile |
|---|---|---|---|---|
| authors.books | 2 | 896 | 6 | 5875 |
| authors.coauthors | 3 | 631 | 6 | 5723 |
| authors.create | 2 | 481 | 3 | 868 |
| authors.get | 2 | 670 | 5 | 6149 |
| authors.photo | 2 | 363 | 4 | 1162 |
| authors.search | 3 | 728 | 5 | 5867 |
| authors.top5 | 84 | 7527 | 176 | 15848 |
| authors.update | 2 | 639 | 3 | 2503 |
| books.avgDuration | 2 | 10328 | 10 | 30860 |
| books.create | 3 | 1696 | 11 | 10449 |
| books.get | 2 | 9211 | 4 | 28174 |
| books.lookupIsbn | 14 | 1446 | 27 | 10647 |
| books.photo | 2 | 435 | 6 | 5953 |
| books.registerIsbn | 8 | 3719 | 17 | 13699 |
| books.search | 4 | 688 | 7 | 6620 |
| books.searchAuthor | 3 | 7823 | 6 | 28239 |
| books.searchGenre | 11 | 10775 | 22 | 28494 |
| books.searchTitle | 4 | 8537 | 9 | 29079 |
| books.suggestions | 7 | 9766 | 15 | 28423 |
| books.top5 | 84 | 21230 | 235 | 39447 |
| books.update | 3 | 998 | 4 | 8413 |
| genres.avgDurationPerMonth | 49 | 5266 | 81 | 12149 |
| genres.avgLendings | 10 | 1605 | 20 | 7419 |
| genres.create | 2 | 622 | 5 | 4302 |
| genres.delete | 38 |  | 38 |  |
| genres.lendingsPerMonth | 48 | 3707 | 86 | 8827 |
| genres.list | 2 | 360 | 5 | 1839 |
| genres.rename | 3 | 1537 | 3 | 1537 |
| genres.top5 | 4 | 539 | 6 | 2148 |
| lending.avgDuration | 7 | 1314 | 16 | 8103 |
| lending.create | 9 | 29354 | 21 | 42770 |
| lending.get | 3 | 706 | 5 | 7499 |
| lending.overdue | 7 | 1433 | 17 | 11311 |
| lending.renew | 4 | 29390 | 13 | 42321 |
| lending.return | 3 | 29787 | 6 | 42009 |
| lending.search | 3 | 27993 | 8 | 37914 |
| readers.byName | 4 | 1242 | 13 | 2816 |
| readers.byPhone | 3 | 545 | 6 | 3746 |
| readers.channels | 3 | 765 | 4 | 3071 |
| readers.get | 6 | 894 | 9 | 3698 |
| readers.lendings | 3 | 640 | 6 | 2805 |
| readers.me | 2 | 616 | 5 | 3426 |
| readers.photo | 3 | 453 | 5 | 2317 |
| readers.register | 64 | 3517 | 98 | 10933 |
| readers.search | 7 | 781 | 17 | 2797 |
| readers.top5 | 28 | 2354 | 41 | 6844 |
| readers.top5ByGenre | 10 | 2981 | 20 | 8994 |
| readers.update | 3 | 2363 | 5 | 7636 |
| users.create | 60 | 4483 | 124 | 30265 |
| users.delete |  | 10773 |  | 10773 |
| users.get | 2 | 446 | 3 | 3783 |
| users.login | 65 | 2612 | 108 | 19038 |
| users.search | 2 | 873 | 3 | 20608 |
| users.update | 4 | 3578 | 4 | 16629 |

## Each operation at 150 requests per second

Milliseconds, median of the runs.

| Operation | Monolith, median | Microservices, median | Monolith, 95th percentile | Microservices, 95th percentile |
|---|---|---|---|---|
| authors.books | 2 | 2628 | 9 | 17045 |
| authors.coauthors | 3 | 4427 | 11 | 18330 |
| authors.create | 2 | 484 | 3 | 8478 |
| authors.get | 2 | 2900 | 3 | 15542 |
| authors.photo | 2 | 338 | 4 | 10708 |
| authors.search | 3 | 3743 | 5 | 18536 |
| authors.top5 | 89 | 12388 | 194 | 27113 |
| authors.update | 2 | 606 | 4 | 7704 |
| books.avgDuration | 2 | 3202 | 5 | 25531 |
| books.create | 3 | 1811 | 7 | 6285 |
| books.get | 2 | 3262 | 6 | 24009 |
| books.lookupIsbn | 14 | 1672 | 42 | 15949 |
| books.photo | 2 | 360 | 5 | 8881 |
| books.registerIsbn | 7 | 2354 | 12 | 14355 |
| books.search | 4 | 527 | 8 | 8755 |
| books.searchAuthor | 3 | 3991 | 7 | 27435 |
| books.searchGenre | 10 | 6844 | 27 | 27427 |
| books.searchTitle | 4 | 3499 | 11 | 22271 |
| books.suggestions | 6 | 4998 | 15 | 27496 |
| books.top5 | 90 | 17502 | 229 | 32896 |
| books.update | 3 | 1000 | 6 | 10667 |
| genres.avgDurationPerMonth | 53 | 3631 | 76 | 25213 |
| genres.avgLendings | 10 | 1570 | 20 | 10761 |
| genres.create | 2 | 546 | 3 | 3920 |
| genres.delete | 3 |  | 3 |  |
| genres.lendingsPerMonth | 51 | 10605 | 110 | 27983 |
| genres.list | 2 | 446 | 4 | 10138 |
| genres.rename | 3 | 1381 | 16 | 4924 |
| genres.top5 | 4 | 394 | 16 | 9227 |
| lending.avgDuration | 7 | 1026 | 22 | 10008 |
| lending.create | 10 | 28255 | 22 | 39203 |
| lending.get | 2 | 623 | 5 | 7466 |
| lending.overdue | 7 | 1053 | 15 | 6273 |
| lending.renew | 4 | 28713 | 14 | 40820 |
| lending.return | 3 | 28239 | 9 | 44635 |
| lending.search | 3 | 27538 | 9 | 35359 |
| readers.byName | 4 | 981 | 15 | 12026 |
| readers.byPhone | 3 | 620 | 4 | 8463 |
| readers.channels | 3 | 2140 | 8 | 2898 |
| readers.get | 6 | 899 | 15 | 11279 |
| readers.lendings | 4 | 792 | 13 | 9680 |
| readers.me | 2 | 545 | 4 | 8535 |
| readers.photo | 3 | 442 | 10 | 1693 |
| readers.register | 66 | 2931 | 136 | 14370 |
| readers.search | 7 | 599 | 23 | 4499 |
| readers.top5 | 28 | 2400 | 63 | 13238 |
| readers.top5ByGenre | 10 | 2204 | 18 | 15297 |
| readers.update | 3 | 2044 | 6 | 8458 |
| users.create | 60 | 4447 | 108 | 15623 |
| users.delete | 4 |  | 4 |  |
| users.get | 2 | 542 | 3 | 1176 |
| users.login | 65 | 2449 | 118 | 14608 |
| users.search | 2 | 871 | 3 | 5215 |
| users.update | 3 | 8270 | 9 | 8270 |

## Each operation at 188 requests per second

Milliseconds, median of the runs.

| Operation | Monolith, median | Microservices, median | Monolith, 95th percentile | Microservices, 95th percentile |
|---|---|---|---|---|
| authors.books | 1350 | 1443 | 2741 | 13817 |
| authors.coauthors | 1346 | 999 | 2891 | 12028 |
| authors.create | 1294 | 361 | 2811 | 1253 |
| authors.get | 1343 | 913 | 2783 | 12431 |
| authors.photo | 1360 | 274 | 2696 | 1670 |
| authors.search | 1349 | 1174 | 2772 | 12014 |
| authors.top5 | 2037 | 9876 | 3503 | 23983 |
| authors.update | 1315 | 544 | 2866 | 2172 |
| books.avgDuration | 1285 | 5809 | 2844 | 27499 |
| books.create | 1305 | 1714 | 2708 | 18521 |
| books.get | 1316 | 4395 | 2778 | 28388 |
| books.lookupIsbn | 1525 | 1633 | 3004 | 16828 |
| books.photo | 1355 | 435 | 2687 | 14864 |
| books.registerIsbn | 1325 | 1722 | 2702 | 11369 |
| books.search | 1347 | 638 | 2747 | 14685 |
| books.searchAuthor | 1312 | 3380 | 2777 | 27119 |
| books.searchGenre | 1345 | 5270 | 2755 | 27357 |
| books.searchTitle | 1334 | 5026 | 2712 | 28268 |
| books.suggestions | 1417 | 7128 | 2695 | 27345 |
| books.top5 | 2024 | 17087 | 3478 | 37396 |
| books.update | 1330 | 1207 | 2772 | 16245 |
| genres.avgDurationPerMonth | 1845 | 5272 | 3292 | 15949 |
| genres.avgLendings | 1460 | 1446 | 2883 | 3170 |
| genres.create | 1356 | 792 | 2244 | 7800 |
| genres.delete | 1307 |  | 3225 |  |
| genres.lendingsPerMonth | 1787 | 4075 | 2841 | 16708 |
| genres.list | 1334 | 447 | 2729 | 7057 |
| genres.rename | 979 | 1159 | 1985 | 1422 |
| genres.top5 | 1406 | 618 | 2769 | 5620 |
| lending.avgDuration | 1227 | 887 | 2622 | 8012 |
| lending.create | 1410 | 27761 | 2751 | 38862 |
| lending.get | 1319 | 636 | 2774 | 10646 |
| lending.overdue | 1378 | 1270 | 2628 | 10759 |
| lending.renew | 1364 | 28021 | 2849 | 37972 |
| lending.return | 1357 | 27995 | 2685 | 35566 |
| lending.search | 1388 | 26158 | 2868 | 31189 |
| readers.byName | 1405 | 901 | 2712 | 7854 |
| readers.byPhone | 1320 | 615 | 2602 | 5468 |
| readers.channels | 1300 | 1260 | 2581 | 3801 |
| readers.get | 1341 | 1029 | 2744 | 9689 |
| readers.lendings | 1355 | 805 | 2626 | 10834 |
| readers.me | 1352 | 707 | 2795 | 9074 |
| readers.photo | 1280 | 523 | 2637 | 2360 |
| readers.register | 1746 | 4205 | 3834 | 13837 |
| readers.search | 1381 | 644 | 2728 | 6558 |
| readers.top5 | 1475 | 2569 | 2763 | 14721 |
| readers.top5ByGenre | 1376 | 1674 | 2735 | 13081 |
| readers.update | 1335 | 1863 | 2596 | 5803 |
| users.create | 1283 | 2713 | 2615 | 8194 |
| users.delete | 1281 | 1455 | 1693 | 1455 |
| users.get | 1450 | 453 | 2650 | 2536 |
| users.login | 1702 | 3527 | 2986 | 12199 |
| users.search | 1414 | 723 | 2625 | 5340 |
| users.update | 1591 | 1253 | 2600 | 2952 |
