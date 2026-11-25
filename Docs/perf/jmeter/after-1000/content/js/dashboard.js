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
    createTable($("#apdexTable"), {"supportsControllersDiscrimination": true, "overall": {"data": [0.9992994547106937, 500, 1500, "Total"], "isController": false}, "titles": ["Apdex", "T (Toleration threshold)", "F (Frustration threshold)", "Label"], "items": [{"data": [1.0, 500, 1500, "08 Comments page 0"], "isController": false}, {"data": [1.0, 500, 1500, "06 Summaries"], "isController": false}, {"data": [1.0, 500, 1500, "01 Post list"], "isController": false}, {"data": [0.9930472535078336, 500, 1500, "04 Popular"], "isController": false}, {"data": [1.0, 500, 1500, "05 Top-rated"], "isController": false}, {"data": [1.0, 500, 1500, "09 Comments page 50"], "isController": false}, {"data": [1.0, 500, 1500, "00 Login"], "isController": false}, {"data": [0.9999673074408265, 500, 1500, "10 Stats"], "isController": false}, {"data": [1.0, 500, 1500, "03 One post"], "isController": false}, {"data": [1.0, 500, 1500, "02 Feed"], "isController": false}, {"data": [1.0, 500, 1500, "07 Search"], "isController": false}]}, function(index, item){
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
    createTable($("#statisticsTable"), {"supportsControllersDiscrimination": true, "overall": {"data": ["Total", 158448, 0, 0.0, 4.662488639806063, 0, 1548, 3.0, 10.0, 13.0, 38.0, 530.5758888807035, 2398.193145183569, 105.37621930188793], "isController": false}, "titles": ["Label", "#Samples", "FAIL", "Error %", "Average", "Min", "Max", "Median", "90th pct", "95th pct", "99th pct", "Transactions/s", "Received", "Sent"], "items": [{"data": ["08 Comments page 0", 15498, 0, 0.0, 1.72538392050587, 0, 166, 1.0, 3.0, 5.0, 10.0, 54.13373106384763, 190.8365785926732, 9.674289828793082], "isController": false}, {"data": ["06 Summaries", 15686, 0, 0.0, 1.713629988524804, 0, 130, 1.0, 3.0, 4.0, 12.0, 54.28207577204712, 160.7199399941863, 9.43575145256288], "isController": false}, {"data": ["01 Post list", 16202, 0, 0.0, 3.089063078632275, 1, 132, 2.0, 5.0, 8.0, 19.0, 54.51786249062039, 642.4424616539839, 8.944336814867407], "isController": false}, {"data": ["04 Popular", 15893, 0, 0.0, 16.943434216321606, 0, 1548, 1.0, 3.0, 6.0, 743.119999999999, 54.192382446209976, 102.8220714912879, 9.31431573294234], "isController": false}, {"data": ["05 Top-rated", 15779, 0, 0.0, 3.3969833322770815, 0, 500, 1.0, 3.0, 5.0, 27.0, 54.25095925075296, 86.61573704689155, 10.066095954729555], "isController": false}, {"data": ["09 Comments page 50", 15390, 0, 0.0, 1.7703053931124044, 0, 112, 1.0, 3.0, 5.0, 11.0, 54.02729800320162, 194.5242796469971, 9.708030109950291], "isController": false}, {"data": ["00 Login", 1000, 0, 0.0, 73.4670000000002, 61, 178, 72.0, 83.0, 88.0, 114.88000000000011, 8.296620786353717, 7.694427095000456, 2.1219012769536465], "isController": false}, {"data": ["10 Stats", 15294, 0, 0.0, 4.122793252255806, 0, 507, 1.0, 4.5, 7.0, 68.04999999999927, 53.918181433587634, 36.167698585106045, 23.423642653453882], "isController": false}, {"data": ["03 One post", 16004, 0, 0.0, 1.395026243439136, 0, 132, 1.0, 2.0, 4.0, 9.0, 54.35125910580564, 59.65305275317961, 8.439306833811619], "isController": false}, {"data": ["02 Feed", 16103, 0, 0.0, 6.02055517605413, 2, 119, 5.0, 9.0, 12.0, 19.0, 54.39853522915759, 638.486208074904, 8.818512546914219], "isController": false}, {"data": ["07 Search", 15599, 0, 0.0, 1.8699275594589404, 0, 116, 1.0, 3.0, 5.0, 11.0, 54.20648434513674, 332.43237125677626, 10.057843774976545], "isController": false}]}, function(index, item){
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
    createTable($("#top5ErrorsBySamplerTable"), {"supportsControllersDiscrimination": false, "overall": {"data": ["Total", 158448, 0, "", "", "", "", "", "", "", "", "", ""], "isController": false}, "titles": ["Sample", "#Samples", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors", "Error", "#Errors"], "items": [{"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}, {"data": [], "isController": false}]}, function(index, item){
        return item;
    }, [[0, 0]], 0);

});
