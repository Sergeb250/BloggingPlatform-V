/*
   Licensed to the Apache Software Foundation (ASF) under one or more
   contributor license agreements.  See the NOTICE file distributed with
   this work for additional information regarding copyright ownership.
   The ASF licenses this file to You under the Apache License, Version 2.0
   (the "License"); you may not use this file except in compliance with
   the License.  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

   Unless required by applicable law or agreed to in writing, software
   distributed under the License is distributed on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
   See the License for the specific language governing permissions and
   limitations under the License.
*/
var showControllersOnly = false;
var seriesFilter = "";
var filtersOnlySampleSeries = true;

/*
 * Add header in statistics table to group metrics by category
 * format
 *
 */
function summaryTableHeader(header) {
    var newRow = header.insertRow(-1);
    newRow.className = "tablesorter-no-sort";
    var cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 1;
    cell.innerHTML = "Requests";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 3;
    cell.innerHTML = "Executions";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 7;
    cell.innerHTML = "Response Times (ms)";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 1;
    cell.innerHTML = "Throughput";
    newRow.appendChild(cell);

    cell = document.createElement('th');
    cell.setAttribute("data-sorter", false);
    cell.colSpan = 2;
    cell.innerHTML = "Network (KB/sec)";
    newRow.appendChild(cell);
}

/*
 * Populates the table identified by id parameter with the specified data and
 * format
 *
 */
function createTable(table, info, formatter, defaultSorts, seriesIndex, headerCreator) {
    var tableRef = table[0];

    // Create header and populate it with data.titles array
    var header = tableRef.createTHead();

    // Call callback is available
    if(headerCreator) {
        headerCreator(header);
    }

    var newRow = header.insertRow(-1);
    for (var index = 0; index < info.titles.length; index++) {
        var cell = document.createElement('th');
        cell.innerHTML = info.titles[index];
        newRow.appendChild(cell);
    }

    var tBody;

    // Create overall body if defined
    if(info.overall){
        tBody = document.createElement('tbody');
        tBody.className = "tablesorter-no-sort";
        tableRef.appendChild(tBody);
        var newRow = tBody.insertRow(-1);
        var data = info.overall.data;
        for(var index=0;index < data.length; index++){
            var cell = newRow.insertCell(-1);
            cell.innerHTML = formatter ? formatter(index, data[index]): data[index];
        }
    }

    // Create regular body
    tBody = document.createElement('tbody');
    tableRef.appendChild(tBody);

    var regexp;
    if(seriesFilter) {
        regexp = new RegExp(seriesFilter, 'i');
    }
    // Populate body with data.items array
    for(var index=0; index < info.items.length; index++){
        var item = info.items[index];
        if((!regexp || filtersOnlySampleSeries && !info.supportsControllersDiscrimination || regexp.test(item.data[seriesIndex]))
                &&
                (!showControllersOnly || !info.supportsControllersDiscrimination || item.isController)){
            if(item.data.length > 0) {
                var newRow = tBody.insertRow(-1);
                for(var col=0; col < item.data.length; col++){
                    var cell = newRow.insertCell(-1);
                    cell.innerHTML = formatter ? formatter(col, item.data[col]) : item.data[col];
                }
            }
        }
    }

    // Add support of columns sort
    table.tablesorter({sortList : defaultSorts});
}

$(document).ready(function() {

    // Customize table sorter default options
    $.extend( $.tablesorter.defaults, {
        theme: 'blue',
        cssInfoBlock: "tablesorter-no-sort",
        widthFixed: true,
        widgets: ['zebra']
    });

    var data = {"OkPercent": 100.0, "KoPercent": 0.0};
    var dataset = [
        {
            "label" : "FAIL",
            "data" : data.KoPercent,
            "color" : "#FF6347"
        },
        {
            "label" : "PASS",
            "data" : data.OkPercent,
            "color" : "#9ACD32"
        }];
    $.plot($("#flot-requests-summary"), dataset, {
        series : {
            pie : {
                show : true,
                radius : 1,
                label : {
                    show : true,
                    radius : 3 / 4,
                    formatter : function(label, series) {
                        return '<div style="font-size:8pt;text-align:center;padding:2px;color:white;">'
                            + label
                            + '<br/>'
                            + Math.round10(series.percent, -2)
                            + '%</div>';
                    },
                    background : {
                        opacity : 0.5,
                        color : '#000'
                    }
                }
            }
        },
        legend : {
            show : true
        }
    });

    // Creates APDEX table
    createTable($("#apdexTable"), {"supportsControllersDiscrimination": true, "overall": {"data": [0.5930187955504411, 500, 1500, "Total"], "isController": false}, "titles": ["Apdex", "T (Toleration threshold)", "F (Frustration threshold)", "Label"], "items": [{"data": [0.6202702702702703, 500, 1500, "08 Comments page 0"], "isController": false}, {"data": [0.3854033290653009, 500, 1500, "06 Summaries"], "isController": false}, {"data": [0.4269938650306748, 500, 1500, "01 Post list"], "isController": false}, {"data": [0.9193341869398207, 500, 1500, "04 Popular"], "isController": false}, {"data": [0.9270166453265045, 500, 1500, "05 Top-rated"], "isController": false}, {"data": [0.5418918918918919, 500, 1500, "09 Comments page 50"], "isController": false}, {"data": [0.82, 500, 1500, "00 Login"], "isController": false}, {"data": [0.08648648648648649, 500, 1500, "10 Stats"], "isController": false}, {"data": [1.0, 500, 1500, "03 One post"], "isController": false}, {"data": [0.5469543147208121, 500, 1500, "02 Feed"], "isController": false}, {"data": [0.42506459948320413, 500, 1500, "07 Search"], "isController": false}]}, function(index, item){
        switch(index){
            case 0:
                item = item.toFixed(3);
                break;
            case 1:
            case 2:
                item = formatDuration(item);
                break;
        }
        return item;
    }, [[0, 0]], 3);

    // Create statistics table
    createTable($("#statisticsTable"), {"supportsControllersDiscrimination": true, "overall": {"data": ["Total", 7821, 0, 0.0, 1614.2082853854943, 0, 16921, 345.0, 5244.000000000001, 6920.0, 9510.579999999998, 25.68633182366059, 116.1319769337003, 5.09920916145014], "isController": false}, "titles": ["Label", "#Samples", "FAIL", "Error %", "Average", "Min", "Max", "Median", "90th pct", "95th pct", "99th pct", "Transactions/s", "Received", "Sent"], "items": [{"data": ["08 Comments page 0", 740, 0, 0.0, 1115.477027027027, 6, 8972, 513.5, 3115.999999999999, 4790.65, 7424.240000000002, 2.713077399698628, 9.56438193965786, 0.4848566056102041], "isController": false}, {"data": ["06 Summaries", 781, 0, 0.0, 2539.2855313700356, 49, 13034, 1612.0, 5531.600000000001, 7264.899999999997, 9353.899999999992, 2.6738059453667153, 7.916661361920689, 0.46478267409694857], "isController": false}, {"data": ["01 Post list", 815, 0, 0.0, 2224.8674846625777, 55, 9834, 1375.0, 5640.0, 7085.999999999998, 8760.400000000009, 2.6967823911691133, 31.77903544324845, 0.44244086105118263], "isController": false}, {"data": ["04 Popular", 781, 0, 0.0, 676.9705505761847, 0, 13966, 2.0, 17.800000000000068, 7301.599999999997, 12485.479999999976, 2.7159549311448044, 5.153075390788009, 0.4668047537905133], "isController": false}, {"data": ["05 Top-rated", 781, 0, 0.0, 369.346991037132, 1, 7175, 2.0, 23.400000000000205, 4262.699999999998, 6786.5199999999995, 2.7263460679177833, 4.352869574143697, 0.5058649930706826], "isController": false}, {"data": ["09 Comments page 50", 740, 0, 0.0, 1626.710810810812, 7, 10686, 806.0, 5010.9, 6784.149999999998, 9154.59, 2.6682339536376323, 9.606934518068272, 0.4794482885442621], "isController": false}, {"data": ["00 Login", 100, 0, 0.0, 516.6399999999999, 73, 4396, 115.0, 1687.4000000000008, 2459.499999999999, 4393.809999999999, 0.8350800424220661, 0.7727263119107467, 0.21278230924684133], "isController": false}, {"data": ["10 Stats", 740, 0, 0.0, 4084.774324324323, 524, 16921, 3334.0, 8489.599999999999, 9631.74999999999, 12004.890000000003, 2.5832306440971435, 1.7327854077140852, 1.1194317634389082], "isController": false}, {"data": ["03 One post", 781, 0, 0.0, 3.6709346991037135, 0, 422, 2.0, 3.0, 4.0, 50.1599999999994, 2.7150957236373245, 2.9799634040034624, 0.4215822461507173], "isController": false}, {"data": ["02 Feed", 788, 0, 0.0, 1574.0380710659913, 4, 10767, 815.0, 4689.600000000002, 6586.749999999998, 9187.33, 2.624304792353548, 30.802021019624007, 0.42542440969793854], "isController": false}, {"data": ["07 Search", 774, 0, 0.0, 2150.2260981912136, 77, 10215, 1358.5, 5452.5, 7180.25, 9129.5, 2.6645735649515623, 16.341057751146387, 0.49440329818437195], "isController": false}]}, function(index, item){
        switch(index){
            // Errors pct
            case 3:
                item = item.toFixed(2) + '%';
                break;
            // Mean
            case 4:
            // Mean
            case 7:
            // Median
            case 8:
            // Percentile 1
            case 9:
            // Percentile 2
            case 10:
            // Percentile 3
            case 11:
            // Throughput
            case 12:
            // Kbytes/s
            case 13:
            // Sent Kbytes/s
                item = item.toFixed(2);
                break;
        }
        return item;
    }, [[0, 0]], 0, summaryTableHeader);

    // Create error table
    createTable($("#errorsTable"), {"supportsControllersDiscrimination": false, "titles": ["Type of error", "Number of errors", "% in errors", "% in all samples"], "items": []}, function(index, item){
        switch(index){
            case 2:
            case 3:
                item = item.toFixed(2) + '%';
                break;
        }
        return item;
    }, [[1, 1]]);

        // Create top5 errors by sampler
    createTable($("#top5ErrorsBySamplerTable"), {"supportsControllersDiscrimination": false, "overall": {"data": ["Total", 7821, 0, "", "", "", "", "", "", "", "", "", ""], "isController": false}, "titles": ["Sample", "#Samples", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors"], "items": [{"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}]}, function(index, item){
        return item;
    }, [[0, 0]], 0);

});
