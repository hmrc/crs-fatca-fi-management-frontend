# crs-fatca-fi-management-frontend

This service is used to manage financial institution (FI) details. Users are able to add FIs and change the details of
previously added FIs

## Running the service

Service manager profile: CRS_FATCA_ALL

Port: 10033

Link: http://localhost:10033/manage-your-crs-and-fatca-financial-institutions

 ---

### Dependencies

| Service                       | Link                                                  |
|-------------------------------|-------------------------------------------------------| 
| Auth                          | https://github.com/hmrc/auth                          |
| Address Lookup                | https://github.com/hmrc/address-lookup                |
| crs-fatca-fi-management       | https://github.com/hmrc/crs-fatca-fi-management       |
| crs-fatca-registration        | https://github.com/hmrc/crs-fatca-registration        |
| crs-fatca-reporting           | https://github.com/hmrc/crs-fatca-reporting           |
| crs-fatca-fi-management-stubs | https://github.com/hmrc/crs-fatca-fi-management-stubs |

### Endpoints used

| Service                 | HTTP Method | Route                                         |
|-------------------------|-------------|-----------------------------------------------|
| address-lookup          | POST        | /lookup                                       |
| crs-fatca-fi-management | GET         | /financial-institutions/$subscriptionId       |
| crs-fatca-fi-management | GET         | /financial-institutions/$subscriptionId/$fiId |
| crs-fatca-fi-management | POST        | /financial-institutions/create                |
| crs-fatca-fi-management | PUT         | /financial-institutions/update                |
| crs-fatca-fi-management | POST        | /financial-institutions/remove                |
| crs-fatca-registration  | POST        | /registration/organisation/utr-only           |
| crs-fatca-registration  | POST        | /subscription/read-subscription               |
| crs-fatca-reporting     | GET         | /files/details/$subscriptionId?page=$page     |
 ---

## Tests and prototype

[View the prototype here](https://crs-fatca-prototype-019ff249bf18.herokuapp.com/)

[View the journey tests here](https://github.com/hmrc/crs-fatca-fi-management-upload-ui-tests)

 ---

## Running Tests

Run unit tests:

 ```
 sbt test
 ```

Run integration tests:

 ```
 sbt it:test
 ```

 ---

### License

This code is open source software licensed under the [Apache 2.0 License]("http://www.apache.org/licenses/LICENSE-2.0.html").