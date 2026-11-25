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

    var data = {"OkPercent": 78.76039871093457, "KoPercent": 21.239601289065426};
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
    createTable($("#apdexTable"), {"supportsControllersDiscrimination": true, "overall": {"data": [0.0682005545979165, 500, 1500, "Total"], "isController": false}, "titles": ["Apdex", "T (Toleration threshold)", "F (Frustration threshold)", "Label"], "items": [{"data": [0.018473895582329317, 500, 1500, "08 Comments page 0"], "isController": false}, {"data": [0.01216640502354788, 500, 1500, "06 Summaries"], "isController": false}, {"data": [0.03555413196668802, 500, 1500, "01 Post list"], "isController": false}, {"data": [0.16666666666666666, 500, 1500, "04 Popular"], "isController": false}, {"data": [0.15057915057915058, 500, 1500, "05 Top-rated"], "isController": false}, {"data": [0.01868131868131868, 500, 1500, "09 Comments page 50"], "isController": false}, {"data": [0.0645, 500, 1500, "00 Login"], "isController": false}, {"data": [0.0, 500, 1500, "10 Stats"], "isController": false}, {"data": [0.19213649851632048, 500, 1500, "03 One post"], "isController": false}, {"data": [0.03934871099050204, 500, 1500, "02 Feed"], "isController": false}, {"data": [0.003977724741447892, 500, 1500, "07 Search"], "isController": false}]}, function(index, item){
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
    createTable($("#statisticsTable"), {"supportsControllersDiscrimination": true, "overall": {"data": ["Total", 13343, 2834, 21.239601289065426, 17355.375402832902, 0, 30021, 18573.0, 30002.0, 30002.0, 30003.0, 40.635154601185896, 167.4483564297374, 6.036925870078968], "isController": false}, "titles": ["Label", "#Samples", "FAIL", "Error %", "Average", "Min", "Max", "Median", "90th pct", "95th pct", "99th pct", "Transactions/s", "Received", "Sent"], "items": [{"data": ["08 Comments page 0", 1245, 660, 53.01204819277108, 22433.54377510044, 528, 30021, 30000.0, 30002.0, 30003.0, 30003.0, 4.248117350403145, 13.161746375025164, 0.3567254980448423], "isController": false}, {"data": ["06 Summaries", 1274, 163, 12.794348508634222, 17707.880690737817, 673, 30004, 20171.0, 30001.0, 30001.0, 30002.0, 4.1651001225991005, 12.203619866162649, 0.6313789844707806], "isController": false}, {"data": ["01 Post list", 1561, 274, 17.55285073670724, 18106.573350416405, 78, 30004, 21817.0, 30001.0, 30002.0, 30003.0, 4.843734485155396, 49.372159692550085, 0.6551870392091153], "isController": false}, {"data": ["04 Popular", 1305, 69, 5.287356321839081, 12132.253639846744, 1, 30003, 10565.0, 24153.6, 30000.0, 30002.0, 4.079795166146141, 7.918210389448492, 0.6641390694315484], "isController": false}, {"data": ["05 Top-rated", 1295, 52, 4.015444015444015, 10594.984555984558, 1, 30003, 7706.0, 21406.800000000003, 29234.600000000006, 30002.0, 4.12369164339461, 6.769651445560902, 0.7344144059336579], "isController": false}, {"data": ["09 Comments page 50", 910, 370, 40.65934065934066, 20597.379120879108, 42, 30004, 23619.5, 30002.0, 30002.0, 30003.0, 3.1223087242795526, 10.123666531852695, 0.3329247454975279], "isController": false}, {"data": ["00 Login", 1000, 6, 0.6, 14214.159, 80, 30006, 12951.0, 26894.6, 27687.35, 28497.760000000002, 6.712580718783143, 6.297390557664425, 1.7064704348577606], "isController": false}, {"data": ["10 Stats", 674, 299, 44.362017804154306, 24491.207715133536, 2024, 30004, 28542.5, 30002.0, 30002.0, 30003.0, 2.3287070147980002, 3.678739357351148, 0.5624181583866276], "isController": false}, {"data": ["03 One post", 1348, 70, 5.192878338278931, 14123.474777448087, 0, 30004, 15571.0, 27614.100000000013, 30001.0, 30002.51, 4.162986479558748, 4.919732995991427, 0.6128343919661773], "isController": false}, {"data": ["02 Feed", 1474, 314, 21.30257801899593, 18578.504748982403, 7, 30010, 21681.0, 30001.0, 30002.0, 30003.0, 4.535831220304768, 44.52481667425715, 0.5786627452549173], "isController": false}, {"data": ["07 Search", 1257, 557, 44.31185361972951, 21780.196499602233, 914, 30005, 26279.0, 30002.0, 30003.0, 30003.0, 4.253202590494753, 19.651322030794272, 0.4394732812933526], "isController": false}]}, function(index, item){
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
    createTable($("#errorsTable"), {"supportsControllersDiscrimination": false, "titles": ["Type of error", "Number of errors", "% in errors", "% in all samples"], "items": [{"data": ["Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 2834, 100.0, 21.239601289065426], "isController": false}]}, function(index, item){
        switch(index){
            case 2:
            case 3:
                item = item.toFixed(2) + '%';
                break;
        }
        return item;
    }, [[1, 1]]);

        // Create top5 errors by sampler
    createTable($("#top5ErrorsBySamplerTable"), {"supportsControllersDiscrimination": false, "overall": {"data": ["Total", 13343, 2834, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 2834, "", "", "", "", "", "", "", ""], "isController": false}, "titles": ["Sample", "#Samples", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors"], "items": [{"data": ["08 Comments page 0", 1245, 660, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 660, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["06 Summaries", 1274, 163, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 163, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["01 Post list", 1561, 274, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 274, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["04 Popular", 1305, 69, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 69, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["05 Top-rated", 1295, 52, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 52, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["09 Comments page 50", 910, 370, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 370, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["00 Login", 1000, 6, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 6, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["10 Stats", 674, 299, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 299, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["03 One post", 1348, 70, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 70, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["02 Feed", 1474, 314, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 314, "", "", "", "", "", "", "", ""], "isController": false}, {"data": ["07 Search", 1257, 557, "Non HTTP response code: java.net.SocketTimeoutException/Non HTTP response message: Read timed out", 557, "", "", "", "", "", "", "", ""], "isController": false}]}, function(index, item){
        return item;
    }, [[0, 0]], 0);

});
