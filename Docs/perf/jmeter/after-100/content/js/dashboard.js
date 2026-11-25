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
    createTable($("#apdexTable"), {"supportsControllersDiscrimination": true, "overall": {"data": [0.9988648546383301, 500, 1500, "Total"], "isController": false}, "titles": ["Apdex", "T (Toleration threshold)", "F (Frustration threshold)", "Label"], "items": [{"data": [1.0, 500, 1500, "08 Comments page 0"], "isController": false}, {"data": [1.0, 500, 1500, "06 Summaries"], "isController": false}, {"data": [1.0, 500, 1500, "01 Post list"], "isController": false}, {"data": [0.9886363636363636, 500, 1500, "04 Popular"], "isController": false}, {"data": [1.0, 500, 1500, "05 Top-rated"], "isController": false}, {"data": [1.0, 500, 1500, "09 Comments page 50"], "isController": false}, {"data": [1.0, 500, 1500, "00 Login"], "isController": false}, {"data": [1.0, 500, 1500, "10 Stats"], "isController": false}, {"data": [1.0, 500, 1500, "03 One post"], "isController": false}, {"data": [1.0, 500, 1500, "02 Feed"], "isController": false}, {"data": [1.0, 500, 1500, "07 Search"], "isController": false}]}, function(index, item){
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
    createTable($("#statisticsTable"), {"supportsControllersDiscrimination": true, "overall": {"data": ["Total", 15857, 0, 0.0, 6.3038405751403355, 0, 1525, 2.0, 6.0, 9.0, 78.0, 53.14524534891125, 240.53473315834148, 10.550767228551033], "isController": false}, "titles": ["Label", "#Samples", "FAIL", "Error %", "Average", "Min", "Max", "Median", "90th pct", "95th pct", "99th pct", "Transactions/s", "Received", "Sent"], "items": [{"data": ["08 Comments page 0", 1550, 0, 0.0, 1.993548387096776, 0, 103, 2.0, 3.0, 4.0, 7.0, 5.451105343489973, 19.216650610084194, 0.9741721463463526], "isController": false}, {"data": ["06 Summaries", 1567, 0, 0.0, 2.3733248245054224, 0, 121, 1.0, 3.0, 3.0, 17.359999999998536, 5.445926502582211, 16.124508368941537, 0.9466551928316732], "isController": false}, {"data": ["01 Post list", 1626, 0, 0.0, 3.995079950799505, 1, 149, 3.0, 5.0, 7.0, 18.730000000000018, 5.490386758240645, 64.6991666234037, 0.9007665775238558], "isController": false}, {"data": ["04 Popular", 1584, 0, 0.0, 24.604797979797986, 0, 1525, 2.0, 3.0, 5.0, 1153.650000000001, 5.42317173377157, 10.28973159643762, 0.9321076417419886], "isController": false}, {"data": ["05 Top-rated", 1575, 0, 0.0, 4.765079365079366, 0, 494, 2.0, 3.0, 4.0, 19.680000000000064, 5.441899516621116, 8.688454167976754, 1.0097274493730586], "isController": false}, {"data": ["09 Comments page 50", 1542, 0, 0.0, 2.018806744487678, 0, 136, 2.0, 3.0, 4.0, 6.0, 5.446338379378792, 19.60940231778431, 0.9786389275446269], "isController": false}, {"data": ["00 Login", 100, 0, 0.0, 84.62000000000003, 67, 333, 80.0, 94.80000000000001, 111.44999999999987, 330.9299999999989, 0.8346339712718988, 0.77242765810054, 0.21266864822682013], "isController": false}, {"data": ["10 Stats", 1533, 0, 0.0, 4.857142857142857, 1, 333, 2.0, 4.0, 6.0, 20.580000000001064, 5.448981115175039, 3.6551124074508508, 2.361502147557911], "isController": false}, {"data": ["03 One post", 1603, 0, 0.0, 1.683094198378042, 0, 199, 1.0, 2.0, 3.0, 6.0, 5.459251438885673, 5.991776161751184, 0.8476767370925995], "isController": false}, {"data": ["02 Feed", 1618, 0, 0.0, 8.944375772558699, 3, 74, 8.0, 13.0, 17.0, 25.809999999999945, 5.486252157372024, 64.39319395219535, 0.8893729083239805], "isController": false}, {"data": ["07 Search", 1559, 0, 0.0, 2.5561257216164197, 0, 140, 2.0, 3.0, 4.0, 7.400000000000091, 5.446516535190995, 33.401840344617064, 1.0105841227405166], "isController": false}]}, function(index, item){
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
    createTable($("#top5ErrorsBySamplerTable"), {"supportsControllersDiscrimination": false, "overall": {"data": ["Total", 15857, 0, "", "", "", "", "", "", "", "", "", ""], "isController": false}, "titles": ["Sample", "#Samples", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors"], "items": [{"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}]}, function(index, item){
        return item;
    }, [[0, 0]], 0);

});
